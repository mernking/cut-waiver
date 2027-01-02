package com.example.engine.ai

import com.example.engine.SrtParserAndFontEngine
import com.example.engine.TimelineEngine
import com.example.model.AiProviderProfile
import com.example.model.Camera3DSpec
import com.example.model.CaptionStylePreset
import com.example.model.ClipEffect
import com.example.model.ClipKeyframe
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.Extrude3DSpec
import com.example.model.ClipTransition
import com.example.model.CubicBezier
import com.example.model.CutSilenceSettings
import com.example.model.DeviceLibraryEntry
import com.example.model.EffectKeyframe
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.GradenProject
import com.example.model.KeyframeEase
import com.example.model.LinkedAssetFolder
import com.example.model.MaskType
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.MotionBehaviorType
import com.example.model.ProceduralMotionSpec
import com.example.model.ShapeType
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.WheelGrade
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.util.UUID

interface AiToolHost {
    fun currentProject(): GradenProject
    fun updateProject(transform: (GradenProject) -> GradenProject)
    fun linkedAssetFolders(): List<LinkedAssetFolder>
    fun listLibraryMedia(): List<DeviceLibraryEntry>
    suspend fun captureScreenshotBase64(timeMs: Long): LlmImageAttachment?
    suspend fun transcribeClip(clipId: String): String
    suspend fun extractAudioFromMedia(
        clipId: String? = null,
        assetId: String? = null,
        uriString: String? = null,
        libraryEntryId: String? = null,
        startMs: Long? = null
    ): String = "Audio extraction unavailable."
    suspend fun transcribeMedia(
        clipId: String? = null,
        assetId: String? = null,
        uriString: String? = null,
        libraryEntryId: String? = null,
        createCaptions: Boolean = false,
        engine: String? = null,
        profileId: String? = null,
        model: String? = null,
        language: String? = null
    ): String = clipId?.let { transcribeClip(it) } ?: "Missing clip_id, asset_id, uri_string, or library_entry_id."
    suspend fun readAudioClipAttachment(
        clipId: String? = null,
        assetId: String? = null,
        uriString: String? = null,
        startOffsetMs: Long = 0L,
        durationMs: Long = 30_000L
    ): LlmAudioAttachment? = null
    suspend fun analyzeSilence(clipId: String, thresholdDb: Float, minSilenceMs: Long): TimelineEngine.CutSilenceAnalysis?
    suspend fun importUriToAsset(uriString: String, forcedType: MediaType? = null): MediaAsset?
}

data class SubAgentExecutionOutput(
    val summary: String,
    val traces: List<com.example.model.AgentToolTrace>
)

/**
 * Real timeline, motion-graphics, color, audio, and vision tool catalog for the internal AI Director
 * and its specialized Sub-Agents. Every mutating tool applies live to [GradenProject] so the user's
 * atomic Undo checkpoint captures the entire run cleanly.
 */
class AiToolExecutor(
    private val host: AiToolHost,
    private val spawnSubAgentHandler: (suspend (SubAgentRole, String, String?) -> SubAgentExecutionOutput)? = null
) {

    fun allToolDefinitions(includeSubAgentSpawner: Boolean): List<LlmToolDefinition> {
        val list = ArrayList<LlmToolDefinition>(27)
        list += def(
            "inspect_timeline_state",
            "Read current project resolution, FPS, duration, tracks, clips, keyframes, parent rigs, and transcripts."
        )
        list += def(
            "inspect_asset_library",
            "List Project Media Bin assets and linked device Asset Library files (B-roll, SFX, music, images).",
            props = mapOf("query" to strProp("Optional search filter"), "media_type" to strProp("VIDEO, IMAGE, or AUDIO"))
        )
        list += def(
            "capture_frame_screenshot",
            "Capture a real composited video preview screenshot at timeline timestamp (ms) so you can visually inspect framing, text, and color.",
            props = mapOf("time_ms" to numProp("Timeline timestamp in milliseconds")),
            required = listOf("time_ms")
        )
        list += def(
            "capture_timeline_strip",
            "Capture up to 4 evenly-spaced preview frames across a time range for pacing/visual review.",
            props = mapOf(
                "start_ms" to numProp("Start timestamp ms"),
                "end_ms" to numProp("End timestamp ms"),
                "count" to numProp("Number of frames (1..4)")
            ),
            required = listOf("start_ms", "end_ms")
        )
        list += def(
            "extract_audio_from_media",
            "Extract audio from a timeline video clip (separating onto linked A1 track) or import audio from a Media Bin asset, attached file URI, or linked device library entry onto the timeline.",
            props = mapOf(
                "clip_id" to strProp("Optional timeline video clip ID to separate audio from"),
                "asset_id" to strProp("Optional Media Bin asset ID"),
                "uri_string" to strProp("Optional content:// or file:// URI (e.g. from attached file or asset library)"),
                "library_entry_id" to strProp("Optional linked device library entry ID"),
                "start_ms" to numProp("Optional timeline start timestamp in ms")
            )
        )
        list += def(
            "extract_audio_transcript",
            "Transcribe speech from a timeline clip, Media Bin asset, attached file URI, or linked library file using either the user's configured BYOK API endpoint (/audio/transcriptions) or an on-device downloaded Whisper model, returning timestamped words (optionally placing synced kinetic captions).",
            props = mapOf(
                "clip_id" to strProp("Optional target timeline clip ID"),
                "asset_id" to strProp("Optional Media Bin asset ID"),
                "uri_string" to strProp("Optional content:// or file:// URI (e.g. from attached file or asset library)"),
                "library_entry_id" to strProp("Optional linked device library entry ID"),
                "create_captions" to boolProp("If true, also generates word-synced kinetic caption clips on T1"),
                "engine" to strProp("Optional engine override: 'auto' (user setting), 'api' (BYOK /audio/transcriptions endpoint), or 'on_device' (downloaded Whisper ONNX)"),
                "profile_id" to strProp("Optional BYOK AI connector profile ID when engine='api'"),
                "model" to strProp("Optional model ID override (e.g. 'whisper-1', 'gpt-4o-transcribe', or on-device model ID like 'whisper_base_en')"),
                "language" to strProp("Optional ISO-639-1 language code hint (e.g. 'en') for API transcription")
            )
        )
        list += def(
            "read_audio_clip",
            "Extract a short mono 16kHz WAV audio segment (up to ~120s) and attach it directly as input_audio so audio-capable chat models can hear speech, tone, music, or SFX.",
            props = mapOf(
                "clip_id" to strProp("Optional timeline audio/video clip ID"),
                "asset_id" to strProp("Optional Media Bin asset ID"),
                "uri_string" to strProp("Optional content:// or file:// URI"),
                "start_offset_ms" to numProp("Optional start offset in ms (default 0)"),
                "duration_ms" to numProp("Optional duration in ms (default 30000, capped automatically)")
            )
        )
        list += def(
            "detect_silence_segments",
            "Analyze audio peaks/waveform on a clip to locate dead-air/silence segments.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "threshold_db" to numProp("Silence threshold dB (e.g. -34)"),
                "min_silence_ms" to numProp("Minimum silence duration ms (e.g. 420)")
            ),
            required = listOf("clip_id")
        )
        list += def(
            "insert_media_to_timeline",
            "Insert an asset from Media Bin or a Device Asset Library URI onto the timeline at start_ms.",
            props = mapOf(
                "asset_id_or_uri" to strProp("Existing assetId or content:// / file:// URI from inspect_asset_library"),
                "start_ms" to numProp("Start time on timeline in ms"),
                "duration_ms" to numProp("Optional duration override in ms"),
                "track_id" to strProp("Optional explicit trackId"),
                "volume" to numProp("Optional volume 0.0..2.0"),
                "offset_x" to numProp("Optional normalized center offsetX (-0.5..0.5)"),
                "offset_y" to numProp("Optional normalized center offsetY (-0.5..0.5)"),
                "scale" to numProp("Optional uniform scale (e.g. 0.45 for PiP or 1.0 full)")
            ),
            required = listOf("asset_id_or_uri", "start_ms")
        )
        list += def(
            "split_clip",
            "Split an existing timeline clip cleanly into two clips at split_ms.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "split_ms" to numProp("Timeline timestamp ms inside clip bounds")
            ),
            required = listOf("clip_id", "split_ms")
        )
        list += def(
            "trim_clip",
            "Adjust a clip's timeline start_ms and duration_ms non-overlapping.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "start_ms" to numProp("New start timestamp ms"),
                "duration_ms" to numProp("New duration ms")
            ),
            required = listOf("clip_id", "start_ms", "duration_ms")
        )
        list += def(
            "move_clip",
            "Move a clip to new_start_ms (and optionally another track_id).",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "new_start_ms" to numProp("Target timeline position in ms"),
                "track_id" to strProp("Optional target track ID")
            ),
            required = listOf("clip_id", "new_start_ms")
        )
        list += def(
            "ripple_delete",
            "Delete a clip and close the gap cleanly across tracks.",
            props = mapOf("clip_id" to strProp("Target clip ID")),
            required = listOf("clip_id")
        )
        list += def(
            "cut_silence",
            "Automatically trim out silent/dead-air gaps inside a talking audio/video clip and optionally ripple-close gaps.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "threshold_db" to numProp("Threshold in dB (default -34)"),
                "min_silence_ms" to numProp("Minimum silence ms (default 420)"),
                "ripple_close" to boolProp("Close gaps automatically (default true)")
            ),
            required = listOf("clip_id")
        )
        list += def(
            "set_clip_speed",
            "Set playback speed multiplier (0.25..4.0) on a clip.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "speed" to numProp("Speed multiplier (e.g. 1.25)")
            ),
            required = listOf("clip_id", "speed")
        )
        list += def(
            "add_transition",
            "Apply a GLSL transition on clip entry (is_out=false) or exit (is_out=true). Supports WHIP_PAN, WHIP_SPIN, CROSS_ZOOM, FADE, DIRECTIONAL_SLIDE, POP_IN, CAMERA_SHAKE, FLASH_FADE, BURN, GLITCH, LENS_PUSH, etc.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "transition_type" to strProp("GLTransitionType enum name"),
                "duration_ms" to numProp("Duration in ms (120..2000)"),
                "is_out" to boolProp("true for exit transition, false for entry transition")
            ),
            required = listOf("clip_id", "transition_type")
        )
        list += def(
            "add_transform_keyframe",
            "Animate a clip's transform at local offset_ms with AbsentMotion/cubic-Bézier ease curves.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "offset_ms" to numProp("Offset relative to clip start in ms"),
                "offset_x" to numProp("Normalized X (-0.5..0.5)"),
                "offset_y" to numProp("Normalized Y (-0.5..0.5)"),
                "scale" to numProp("Scale multiplier (0.1..4.0)"),
                "rotation_deg" to numProp("Rotation degrees"),
                "opacity" to numProp("Opacity 0.0..1.0"),
                "ease" to strProp("LINEAR, SMOOTH, EASE_IN, EASE_OUT, BOUNCE, HOLD, CUSTOM"),
                "bezier_preset" to strProp("Optional SNAPPY, OVERSHOOT, WHIP, EASE, EASE_IN_OUT"),
                "x1" to numProp("Optional custom cubic bezier x1"),
                "y1" to numProp("Optional custom cubic bezier y1"),
                "x2" to numProp("Optional custom cubic bezier x2"),
                "y2" to numProp("Optional custom cubic bezier y2")
            ),
            required = listOf("clip_id", "offset_ms")
        )
        list += def(
            "apply_motion_behavior",
            "Attach AbsentMotion procedural motion (SWING, OSCILLATE, WIGGLE, PULSE, SPRING_POP, CARD_TILT_3D, NONE) and optional velocity motion blur.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "behavior_type" to strProp("MotionBehaviorType enum name"),
                "frequency_hz" to numProp("Oscillation/spring frequency Hz (0.2..6.0)"),
                "amplitude" to numProp("Motion amplitude (0.0..1.5)"),
                "damping" to numProp("Spring damping (0.1..1.0)"),
                "motion_blur_amount" to numProp("Velocity GL motion blur 0.0..1.0")
            ),
            required = listOf("clip_id", "behavior_type")
        )
        list += def(
            "create_null_controller",
            "Create an invisible Null Object rig clip to animate grouped overlays/B-roll together.",
            props = mapOf(
                "name" to strProp("Null controller name (e.g. Hero Camera Null)"),
                "start_ms" to numProp("Start timestamp ms"),
                "duration_ms" to numProp("Duration ms"),
                "scale" to numProp("Initial scale"),
                "offset_x" to numProp("Initial offsetX"),
                "offset_y" to numProp("Initial offsetY"),
                "motion_blur_amount" to numProp("Optional inherited motion blur 0.0..1.0")
            ),
            required = listOf("name", "start_ms", "duration_ms")
        )
        list += def(
            "link_parent_clip",
            "Link a child clip to a parent clip or Null controller (or pass empty parent_clip_id to unlink).",
            props = mapOf(
                "child_clip_id" to strProp("Child clip ID"),
                "parent_clip_id" to strProp("Parent / Null clip ID (empty to unlink)")
            ),
            required = listOf("child_clip_id")
        )
        list += def(
            "apply_effect",
            "Add or update an EffectCraft GL/Audio effect (HALATION, FILM_GRAIN, CINEMA_DOF, GLOW, VIGNETTE, MOTION_BLUR, CAMERA_SHAKE, CHROMATIC, DRIFT_BLUR, SHARPEN, LIGHT_RAYS, LENS_FLARE, VOICE_ISOLATION, COMPRESSOR, LIMITER, EQ_PARAMETRIC, etc.).",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "effect_type" to strProp("EffectType enum name"),
                "intensity" to numProp("Primary parameter 0.0..1.0"),
                "secondary_param" to numProp("Secondary parameter 0.0..1.0"),
                "tertiary_param" to numProp("Tertiary parameter 0.0..1.0")
            ),
            required = listOf("clip_id", "effect_type")
        )
        list += def(
            "animate_effect_keyframe",
            "Add an animation keyframe inside a clip's Effect (creates the effect if absent).",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "effect_type" to strProp("EffectType enum name"),
                "offset_ms" to numProp("Local offset ms"),
                "intensity" to numProp("Primary value 0.0..1.0")
            ),
            required = listOf("clip_id", "effect_type", "offset_ms", "intensity")
        )
        list += def(
            "set_mask",
            "Add or update a ClipMask (CIRCLE, RECTANGLE, LINEAR_GRADIENT, CHROMA, LUMA) on a clip.",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "mask_type" to strProp("MaskType enum name"),
                "center_x" to numProp("0.0..1.0"),
                "center_y" to numProp("0.0..1.0"),
                "width" to numProp("0.05..1.0"),
                "height" to numProp("0.05..1.0"),
                "feather" to numProp("0.0..0.5"),
                "corner_radius" to numProp("0.0..0.5"),
                "inverted" to boolProp("Invert mask")
            ),
            required = listOf("clip_id", "mask_type")
        )
        list += def(
            "set_color_grade",
            "Adjust primary color grading (exposure, contrast, temp, tint, saturation, shadows, highlights, warm_lift/gain look).",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "exposure" to numProp("-1.0..1.0"),
                "contrast" to numProp("0.5..1.8 (1.0 neutral)"),
                "temp" to numProp("-1.0..1.0"),
                "tint" to numProp("-1.0..1.0"),
                "saturation" to numProp("0.0..100.0 (50.0 neutral)"),
                "shadows" to numProp("-1.0..1.0"),
                "highlights" to numProp("-1.0..1.0")
            ),
            required = listOf("clip_id")
        )
        list += def(
            "generate_kinetic_captions",
            "Generate word-timed kinetic caption clips from provided text segments or existing speech transcript.",
            props = mapOf(
                "source_clip_id" to strProp("Optional talking clip ID to pull Whisper transcript/timing from"),
                "preset" to strProp("HORMOZI_BOLD, BEAST_BURST, IMAN_CARD, OPENMOTION_CALLOUT, SUBMAGIC_GREEN, YOUTUBE_CLASSIC, PILL_HIGHLIGHT"),
                "start_ms" to numProp("Fallback start ms when providing explicit segments"),
                "end_ms" to numProp("Fallback end ms"),
                "text" to strProp("Optional explicit text to split into kinetic word-synced captions"),
                "offset_y" to numProp("Normalized Y position (-0.45 top .. 0.40 bottom; 0.25 ideal lower third)"),
                "text_scale" to numProp("Font scale multiplier (0.8..1.8)")
            )
        )
        list += def(
            "create_motion_card",
            "Create a stylized graphic/UI callout or documentary card clip (IMAN_CARD, OPENMOTION_CALLOUT, BEAST_BURST) with entrance motion.",
            props = mapOf(
                "title" to strProp("Headline / callout text"),
                "start_ms" to numProp("Timeline start ms"),
                "duration_ms" to numProp("Duration ms"),
                "preset" to strProp("IMAN_CARD, OPENMOTION_CALLOUT, BEAST_BURST, PILL_HIGHLIGHT"),
                "offset_x" to numProp("Normalized X (-0.4..0.4)"),
                "offset_y" to numProp("Normalized Y (-0.4..0.4)"),
                "scale" to numProp("Scale (e.g. 1.0)"),
                "behavior" to strProp("SPRING_POP, CARD_TILT_3D, PULSE, SWING")
            ),
            required = listOf("title", "start_ms", "duration_ms")
        )
        list += def(
            "create_shape_layer",
            "Create a parametric Shape layer (ROUNDED_RECT, CIRCLE, ARROW, LINE, STAR) with fill, stroke, and motion behavior.",
            props = mapOf(
                "shape_type" to strProp("ShapeType enum name"),
                "start_ms" to numProp("Start timestamp ms"),
                "duration_ms" to numProp("Duration ms"),
                "fill_hex" to strProp("Hex ARGB color string e.g. 0xFF14161D or #14161D"),
                "stroke_hex" to strProp("Hex stroke color e.g. #FF9100"),
                "width_fraction" to numProp("0.05..0.95"),
                "height_fraction" to numProp("0.02..0.95"),
                "offset_x" to numProp("Normalized X"),
                "offset_y" to numProp("Normalized Y"),
                "behavior" to strProp("Optional MotionBehaviorType")
            ),
            required = listOf("shape_type", "start_ms", "duration_ms")
        )
        list += def(
            "mix_sfx_and_audio",
            "Update clip audio volume, fades, mute state, pan, or apply mastering audio FX (VOICE_ISOLATION, COMPRESSOR, LIMITER, AUTO_DUCK).",
            props = mapOf(
                "clip_id" to strProp("Target clip ID"),
                "volume" to numProp("0.0..2.0"),
                "fade_in_ms" to numProp("Fade in ms"),
                "fade_out_ms" to numProp("Fade out ms"),
                "pan" to numProp("-1.0..1.0"),
                "muted" to boolProp("Mute audio"),
                "voice_clarity" to boolProp("Add VOICE_ISOLATION + COMPRESSOR polish")
            ),
            required = listOf("clip_id")
        )
        list += def(
            "configure_camera_3d",
            "Configure 3D Camera optics, Depth of Field (DoF), aperture, focus distance, sensor size, and look-at target.",
            props = mapOf(
                "clip_id" to strProp("Target CAMERA_3D clip ID"),
                "aperture_fstop" to numProp("Aperture f-stop (e.g. 1.4, 2.8, 5.6, 16.0). Lower values yield shallow depth-of-field."),
                "focus_distance_m" to numProp("Subject focus distance in meters (e.g. 5.0)"),
                "dof_enabled" to boolProp("Enable real camera depth-of-field circular bokeh blur"),
                "focal_length_mm" to numProp("Lens focal length mm (e.g. 24, 35, 50, 85, 135)"),
                "sensor_height_mm" to numProp("Sensor height in mm (e.g. 24.0 for Full Frame, 5.7 for Phone)"),
                "exposure_ev" to numProp("Exposure EV (-3.0..3.0)"),
                "vignette_strength" to numProp("Vignette strength (0.0..1.0)"),
                "target_x" to numProp("Aim point world X"),
                "target_y" to numProp("Aim point world Y"),
                "target_z" to numProp("Aim point world Z")
            ),
            required = listOf("clip_id")
        )
        list += def(
            "configure_extrude_3d",
            "Turn any 2D visual clip (Text, Caption, Shape, Image) into a 3D extruded solid with Shade Smooth and beveling.",
            props = mapOf(
                "clip_id" to strProp("Target visual clip ID"),
                "enabled" to boolProp("Enable 3D solid extrusion (default true)"),
                "depth" to numProp("Extrusion depth in meters (0.02..2.0, default 0.25)"),
                "bevel" to numProp("Edge chamfer bevel in meters (0.0..0.15, default 0.04)"),
                "shade_smooth" to boolProp("Smooth vertex normals across edges for clean non-boxy curves (default true)"),
                "match_front_color" to boolProp("Match front face color or use custom side color (default true)"),
                "side_color_hex" to strProp("Optional side hex color e.g. #94A3B8"),
                "cast_shadows" to boolProp("Cast shadows in the 3D scene (default true)"),
                "metallic" to numProp("PBR metallic factor (0.0..1.0)"),
                "roughness" to numProp("PBR roughness factor (0.0..1.0)")
            ),
            required = listOf("clip_id")
        )
        if (includeSubAgentSpawner) {
            list += def(
                "spawn_subagent",
                "Delegate a focused specialty phase to an internal sub-agent (script_cutter, motion_designer, or sound_mixer). Executes live tools on the timeline and returns a summary.",
                props = mapOf(
                    "role" to strProp("script_cutter, motion_designer, or sound_mixer"),
                    "task" to strProp("Clear goal, target clip IDs, and desired timestamps/style"),
                    "target_clip_id" to strProp("Optional primary clip ID")
                ),
                required = listOf("role", "task")
            )
        }
        return list
    }

    suspend fun execute(call: LlmToolCall, subAgentDepth: Int): LlmToolResult {
        val args = call.arguments
        return try {
            when (call.name) {
                "inspect_timeline_state" -> LlmToolResult(call.id, call.name, runInspectTimeline())
                "inspect_asset_library" -> LlmToolResult(call.id, call.name, runInspectAssets(args))
                "capture_frame_screenshot" -> runCaptureFrame(call)
                "capture_timeline_strip" -> runCaptureStrip(call)
                "extract_audio_from_media" -> {
                    val out = host.extractAudioFromMedia(
                        clipId = args.str("clip_id"),
                        assetId = args.str("asset_id"),
                        uriString = args.str("uri_string"),
                        libraryEntryId = args.str("library_entry_id"),
                        startMs = args.lng("start_ms")
                    )
                    LlmToolResult(call.id, call.name, out)
                }
                "extract_audio_transcript" -> {
                    val text = host.transcribeMedia(
                        clipId = args.str("clip_id"),
                        assetId = args.str("asset_id"),
                        uriString = args.str("uri_string"),
                        libraryEntryId = args.str("library_entry_id"),
                        createCaptions = args.bool("create_captions") ?: false,
                        engine = args.str("engine"),
                        profileId = args.str("profile_id"),
                        model = args.str("model"),
                        language = args.str("language")
                    )
                    LlmToolResult(call.id, call.name, text)
                }
                "read_audio_clip" -> {
                    val startOffset = args.lng("start_offset_ms")?.coerceAtLeast(0L) ?: 0L
                    val durMs = (args.lng("duration_ms") ?: 30_000L).coerceIn(200L, 120_000L)
                    val audio = host.readAudioClipAttachment(
                        clipId = args.str("clip_id"),
                        assetId = args.str("asset_id"),
                        uriString = args.str("uri_string"),
                        startOffsetMs = startOffset,
                        durationMs = durMs
                    )
                    if (audio != null) {
                        LlmToolResult(
                            toolCallId = call.id,
                            toolName = call.name,
                            content = "Attached audio '${audio.label}' (${audio.format}, offset=${startOffset}ms, dur=${durMs}ms) for direct listening.",
                            audios = listOf(audio)
                        )
                    } else {
                        LlmToolResult(call.id, call.name, "Unable to extract audio clip attachment (provide valid clip_id, asset_id, or uri_string).")
                    }
                }
                "detect_silence_segments" -> {
                    val clipId = args.str("clip_id").orEmpty()
                    val thresh = args.flt("threshold_db") ?: -34f
                    val minMs = args.lng("min_silence_ms") ?: 420L
                    val analysis = host.analyzeSilence(clipId, thresh, minMs)
                    val out = if (analysis == null) {
                        "Unable to analyze silence for clip '$clipId'."
                    } else {
                        val ranges = analysis.silenceSpans.take(20).joinToString(", ") { "[${it.startMs}..${it.endMs}]" }
                        "Detected ${analysis.silenceSpans.size} silent gaps (total ${analysis.totalRemovedMs}ms), keeping ${analysis.keptSegments.size} speech segments. Silent ranges: $ranges"
                    }
                    LlmToolResult(call.id, call.name, out)
                }
                "insert_media_to_timeline" -> LlmToolResult(call.id, call.name, runInsertMedia(args))
                "split_clip" -> LlmToolResult(call.id, call.name, runSplitClip(args))
                "trim_clip" -> LlmToolResult(call.id, call.name, runTrimClip(args))
                "move_clip" -> LlmToolResult(call.id, call.name, runMoveClip(args))
                "ripple_delete" -> LlmToolResult(call.id, call.name, runRippleDelete(args))
                "cut_silence" -> runCutSilence(call)
                "set_clip_speed" -> LlmToolResult(call.id, call.name, runSetSpeed(args))
                "add_transition" -> LlmToolResult(call.id, call.name, runAddTransition(args))
                "add_transform_keyframe" -> LlmToolResult(call.id, call.name, runAddTransformKeyframe(args))
                "apply_motion_behavior" -> LlmToolResult(call.id, call.name, runApplyMotionBehavior(args))
                "create_null_controller" -> LlmToolResult(call.id, call.name, runCreateNull(args))
                "link_parent_clip" -> LlmToolResult(call.id, call.name, runLinkParent(args))
                "apply_effect" -> LlmToolResult(call.id, call.name, runApplyEffect(args))
                "animate_effect_keyframe" -> LlmToolResult(call.id, call.name, runAnimateEffectKeyframe(args))
                "set_mask" -> LlmToolResult(call.id, call.name, runSetMask(args))
                "set_color_grade" -> LlmToolResult(call.id, call.name, runSetColorGrade(args))
                "generate_kinetic_captions" -> LlmToolResult(call.id, call.name, runGenerateCaptions(args))
                "create_motion_card" -> LlmToolResult(call.id, call.name, runCreateMotionCard(args))
                "create_shape_layer" -> LlmToolResult(call.id, call.name, runCreateShapeLayer(args))
                "configure_camera_3d" -> LlmToolResult(call.id, call.name, runConfigureCamera3D(args))
                "configure_extrude_3d" -> LlmToolResult(call.id, call.name, runConfigureExtrude3D(args))
                "mix_sfx_and_audio" -> LlmToolResult(call.id, call.name, runMixAudio(args))
                "spawn_subagent" -> runSpawnSubAgent(call, subAgentDepth)
                else -> LlmToolResult(call.id, call.name, "Unknown tool '${call.name}'.")
            }
        } catch (t: Throwable) {
            LlmToolResult(call.id, call.name, "Tool '${call.name}' failed: ${t.message ?: t::class.simpleName}")
        }
    }

    private fun runInspectTimeline(): String {
        val p = host.currentProject()
        return buildString {
            appendLine("Project '${p.name}' (${p.width}x${p.height}, ${p.aspectLabel}, ${p.fps}fps, totalDurationMs=${p.totalDurationMs})")
            appendLine("Tracks (${p.tracks.size}):")
            p.tracks.forEach { t ->
                appendLine("  - id=${t.id}, label=${t.label}, cat=${t.category.name}, muted=${t.isMuted}, visible=${t.isVisible}")
            }
            appendLine("Clips (${p.clips.size}):")
            p.clips.sortedBy { it.startTimeMs }.forEach { c ->
                val motion = c.proceduralMotion?.type?.name ?: "NONE"
                val parent = c.parentClipId ?: "-"
                val nullTag = if (c.isNullController) " [NULL_RIG]" else ""
                appendLine(
                    "  - id=${c.id}, name='${c.name}', type=${c.type.name}$nullTag, track=${c.trackId}, " +
                        "range=${c.startTimeMs}..${c.endTimeMs}ms (dur=${c.durationMs}ms), speed=${c.speed}, " +
                        "scale=${c.transform.scale}, offset=(${c.transform.offsetX},${c.transform.offsetY}), " +
                        "kfs=${c.keyframes.size}, motion=$motion, parent=$parent, fx=${c.effects.map { it.type.name }}"
                )
            }
            if (p.transcripts.isNotEmpty()) {
                appendLine("Transcripts (${p.transcripts.size}):")
                p.transcripts.forEach { doc ->
                    val kept = doc.words.filter { !it.isDeleted }.take(80).joinToString(" ") { it.text }
                    appendLine("  - sourceClipId=${doc.sourceClipId} (${doc.words.size} words): \"$kept\"")
                }
            }
        }
    }

    private fun runInspectAssets(args: JsonObject): String {
        val p = host.currentProject()
        val q = args.str("query").orEmpty().trim().lowercase()
        val mFilter = args.str("media_type")?.let { raw -> MediaType.entries.firstOrNull { it.name.equals(raw, true) } }
        val binAssets = p.assets.filter { !it.fromOtherProject }
            .filter { mFilter == null || it.type == mFilter }
            .filter { q.isEmpty() || it.name.lowercase().contains(q) }
        val libEntries = host.listLibraryMedia().filter { !it.isDirectory }
            .filter { mFilter == null || it.mediaType == mFilter }
            .filter { q.isEmpty() || it.displayName.lowercase().contains(q) || it.folderPath.lowercase().contains(q) }
        return buildString {
            appendLine("Project Bin Assets (${binAssets.size}):")
            binAssets.take(40).forEach { a ->
                appendLine("  - assetId=${a.id}, name='${a.name}', type=${a.type.name}, dur=${a.durationMs}ms, ${a.width}x${a.height}, uri=${a.uriString}")
            }
            appendLine("Linked Device Library Folders (${host.linkedAssetFolders().size}), Files (${libEntries.size}):")
            libEntries.take(60).forEach { e ->
                appendLine("  - libraryEntryId=${e.id}, folder='${e.folderPath}', name='${e.displayName}', type=${e.mediaType.name}, uri=${e.uriString}")
            }
        }
    }

    private suspend fun runCaptureFrame(call: LlmToolCall): LlmToolResult {
        val timeMs = call.arguments.lng("time_ms")?.coerceAtLeast(0L) ?: 0L
        val img = host.captureScreenshotBase64(timeMs)
        return if (img != null) {
            LlmToolResult(
                toolCallId = call.id,
                toolName = call.name,
                content = "Captured frame at ${timeMs}ms (${img.label}).",
                images = listOf(img)
            )
        } else {
            LlmToolResult(call.id, call.name, "No visual frame could be captured at ${timeMs}ms.")
        }
    }

    private suspend fun runCaptureStrip(call: LlmToolCall): LlmToolResult {
        val start = call.arguments.lng("start_ms")?.coerceAtLeast(0L) ?: 0L
        val end = call.arguments.lng("end_ms")?.coerceAtLeast(start + 100L) ?: (start + 3000L)
        val count = (call.arguments.int("count") ?: 3).coerceIn(1, 4)
        val images = ArrayList<LlmImageAttachment>(count)
        for (i in 0 until count) {
            val t = if (count == 1) start else start + ((end - start) * i) / (count - 1)
            host.captureScreenshotBase64(t)?.let { images += it }
        }
        return LlmToolResult(
            toolCallId = call.id,
            toolName = call.name,
            content = "Captured ${images.size} strip frame(s) between ${start}ms and ${end}ms.",
            images = images
        )
    }

    private suspend fun runInsertMedia(args: JsonObject): String {
        val idOrUri = args.str("asset_id_or_uri").orEmpty().trim()
        if (idOrUri.isBlank()) return "Missing asset_id_or_uri."
        val startMs = args.lng("start_ms")?.coerceAtLeast(0L) ?: 0L
        val durationOverride = args.lng("duration_ms")?.coerceAtLeast(150L)
        val trackIdArg = args.str("track_id")
        val proj = host.currentProject()
        val asset = proj.assets.firstOrNull { it.id == idOrUri || it.uriString == idOrUri }
            ?: run {
                val libMatch = host.listLibraryMedia().firstOrNull { !it.isDirectory && (it.id == idOrUri || it.uriString == idOrUri || it.displayName.equals(idOrUri, true)) }
                val targetUri = libMatch?.uriString ?: idOrUri
                host.importUriToAsset(targetUri, libMatch?.mediaType)
            }
            ?: return "Could not resolve or import asset '$idOrUri'."

        val placedDur = (durationOverride ?: asset.durationMs.coerceAtLeast(300L)).coerceAtMost(asset.durationMs.coerceAtLeast(300L))
        val vol = (args.flt("volume") ?: 1f).coerceIn(0f, 2f)
        val ox = args.flt("offset_x") ?: 0f
        val oy = args.flt("offset_y") ?: 0f
        val sc = (args.flt("scale") ?: 1f).coerceIn(0.15f, 4f)
        var newClipId = ""

        host.updateProject { p ->
            val updatedAssets = if (p.assets.any { it.id == asset.id }) p.assets else listOf(asset) + p.assets
            val raw = TimelineClip(
                assetId = asset.id,
                name = asset.name,
                uriString = asset.uriString,
                proxyUriString = asset.proxyVideoPath,
                type = asset.type,
                trackId = trackIdArg ?: p.tracks.firstOrNull { it.category == when (asset.type) {
                    MediaType.AUDIO -> TrackCategory.AUDIO
                    MediaType.TEXT, MediaType.CAPTION -> TrackCategory.TEXT
                    MediaType.SHAPE -> TrackCategory.SHAPE
                    MediaType.OBJECT_3D -> TrackCategory.OBJECT_3D
                    MediaType.CAMERA_3D -> TrackCategory.CAMERA
                    else -> TrackCategory.VIDEO
                } }?.id ?: "V1",
                startTimeMs = startMs,
                durationMs = placedDur,
                sourceDurationMs = asset.durationMs.coerceAtLeast(placedDur),
                sourceWidth = asset.width.coerceAtLeast(1),
                sourceHeight = asset.height.coerceAtLeast(1),
                volume = vol,
                isAnimatedGif = asset.isAnimatedGif,
                waveformPeaks = asset.waveformPeaks,
                transform = com.example.model.ClipTransform(offsetX = ox, offsetY = oy, scale = sc)
            )
            val (nextTracks, nextClips, placed) = if (trackIdArg != null && p.tracks.any { it.id == trackIdArg }) {
                val trackClips = p.clips.filter { it.trackId == trackIdArg }
                val candidate = TimelineEngine.placeClipNonOverlapping(trackClips, raw)
                Triple(p.tracks, p.clips + candidate, candidate)
            } else {
                TimelineEngine.placeAtTimeWithAutoTrack(p.tracks, p.clips, raw)
            }
            newClipId = placed.id
            p.copy(assets = updatedAssets, tracks = nextTracks, clips = nextClips)
        }
        return "Inserted '${asset.name}' as clipId=$newClipId at ${startMs}ms (dur=${placedDur}ms)."
    }

    private fun runSplitClip(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val splitMs = args.lng("split_ms") ?: return "Missing split_ms."
        var ok = false
        host.updateProject { p ->
            val before = p.clips.size
            val next = TimelineEngine.splitClipAt(p.clips, clipId, splitMs)
            ok = next.size > before
            p.copy(clips = next)
        }
        return if (ok) "Split clip '$clipId' at ${splitMs}ms." else "Split ignored (timestamp outside clip bounds)."
    }

    private fun runTrimClip(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val startMs = args.lng("start_ms")?.coerceAtLeast(0L) ?: return "Missing start_ms."
        val durMs = args.lng("duration_ms")?.coerceAtLeast(150L) ?: return "Missing duration_ms."
        host.updateProject { p ->
            val next = TimelineEngine.trimClipNonOverlapping(p.clips, clipId, startMs, durMs)
            p.copy(clips = next)
        }
        return "Trimmed clip '$clipId' to ${startMs}..${startMs + durMs}ms."
    }

    private fun runMoveClip(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val newStart = args.lng("new_start_ms")?.coerceAtLeast(0L) ?: return "Missing new_start_ms."
        val targetTrackId = args.str("track_id")
        host.updateProject { p ->
            val targetIdx = if (targetTrackId != null) p.tracks.indexOfFirst { it.id == targetTrackId }
            else p.tracks.indexOfFirst { t -> p.clips.any { it.id == clipId && it.trackId == t.id } }
            val (nextTracks, nextClips) = TimelineEngine.moveClipWithAutoTrack(
                tracks = p.tracks,
                clips = p.clips,
                clipId = clipId,
                desiredStartMs = newStart,
                targetTrackSlotIndex = targetIdx.coerceAtLeast(0)
            )
            p.copy(tracks = nextTracks, clips = nextClips)
        }
        return "Moved clip '$clipId' to ${newStart}ms."
    }

    private fun runRippleDelete(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        host.updateProject { p ->
            p.copy(clips = TimelineEngine.rippleDelete(p.tracks, p.clips, clipId))
        }
        return "Ripple-deleted clip '$clipId'."
    }

    private suspend fun runCutSilence(call: LlmToolCall): LlmToolResult {
        val clipId = call.arguments.str("clip_id").orEmpty()
        val thresh = call.arguments.flt("threshold_db") ?: -34f
        val minMs = call.arguments.lng("min_silence_ms") ?: 420L
        val ripple = call.arguments.bool("ripple_close") ?: true
        val analysis = host.analyzeSilence(clipId, thresh, minMs)
            ?: return LlmToolResult(call.id, call.name, "No audio waveform available for silence cut on '$clipId'.")
        if (analysis.silenceSpans.isEmpty()) {
            return LlmToolResult(call.id, call.name, "No silent segments above ${minMs}ms found in '$clipId'.")
        }
        host.updateProject { p ->
            val nextClips = TimelineEngine.applySilenceCutToClip(
                tracks = p.tracks,
                clips = p.clips,
                clipId = clipId,
                analysis = analysis,
                rippleClose = ripple
            )
            p.copy(clips = nextClips)
        }
        return LlmToolResult(
            call.id,
            call.name,
            "Cut ${analysis.silenceSpans.size} silent segments (removed ${analysis.totalRemovedMs}ms) on clip '$clipId' (rippleClose=$ripple)."
        )
    }

    private fun runSetSpeed(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val speed = (args.flt("speed") ?: 1f).coerceIn(0.25f, 4f)
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val newDur = (c.durationMs * (c.speed / speed)).toLong().coerceAtLeast(150L)
                    c.copy(speed = speed, durationMs = newDur)
                }
            })
        }
        return "Set clip '$clipId' speed to ${speed}x."
    }

    private fun runAddTransition(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val typeRaw = args.str("transition_type").orEmpty()
        val trType = GLTransitionType.entries.firstOrNull {
            it.name.equals(typeRaw, true) || it.shaderName.equals(typeRaw, true) || it.displayName.equals(typeRaw, true)
        } ?: GLTransitionType.FADE
        val durMs = (args.lng("duration_ms") ?: 350L).coerceIn(100L, 2500L)
        val isOut = args.bool("is_out") ?: false
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val tr = ClipTransition(type = trType, durationMs = durMs)
                    if (isOut) c.copy(transitionOut = tr) else c.copy(transitionIn = tr)
                }
            })
        }
        return "Applied ${trType.displayName} (${durMs}ms, isOut=$isOut) on '$clipId'."
    }

    private fun runAddTransformKeyframe(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val offsetMs = (args.lng("offset_ms") ?: 0L).coerceAtLeast(0L)
        val easeRaw = args.str("ease").orEmpty()
        val presetRaw = args.str("bezier_preset").orEmpty().uppercase()
        val presetBezier = when (presetRaw) {
            "SNAPPY" -> CubicBezier.Snappy
            "OVERSHOOT" -> CubicBezier.Overshoot
            "WHIP" -> CubicBezier.Whip
            "EASE" -> CubicBezier.Ease
            "EASE_IN_OUT" -> CubicBezier.EaseInOut
            else -> null
        }
        val explicitBezier = if (args.flt("x1") != null && args.flt("y1") != null && args.flt("x2") != null && args.flt("y2") != null) {
            CubicBezier(args.flt("x1")!!, args.flt("y1")!!, args.flt("x2")!!, args.flt("y2")!!).clamped()
        } else presetBezier

        val ease = when {
            explicitBezier != null -> KeyframeEase.CUSTOM
            else -> KeyframeEase.entries.firstOrNull { it.name.equals(easeRaw, true) } ?: KeyframeEase.SMOOTH
        }

        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val clampedOffset = offsetMs.coerceIn(0L, c.durationMs)
                    val base = c.transform
                    val kf = ClipKeyframe(
                        timeOffsetMs = clampedOffset,
                        offsetX = args.flt("offset_x") ?: base.offsetX,
                        offsetY = args.flt("offset_y") ?: base.offsetY,
                        scale = (args.flt("scale") ?: base.scale).coerceIn(0.1f, 4.5f),
                        rotationDeg = args.flt("rotation_deg") ?: base.rotationDeg,
                        opacity = (args.flt("opacity") ?: base.opacity).coerceIn(0f, 1f),
                        ease = ease,
                        bezier = explicitBezier
                    )
                    val nextKfs = (c.keyframes.filterNot { kotlin.math.abs(it.timeOffsetMs - clampedOffset) <= 40L } + kf)
                        .sortedBy { it.timeOffsetMs }
                    c.copy(keyframes = nextKfs)
                }
            })
        }
        return "Added transform keyframe at ${offsetMs}ms ($ease) on '$clipId'."
    }

    private fun runApplyMotionBehavior(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val rawType = args.str("behavior_type").orEmpty()
        val type = MotionBehaviorType.entries.firstOrNull { it.name.equals(rawType, true) } ?: MotionBehaviorType.SPRING_POP
        val freq = (args.flt("frequency_hz") ?: 1.4f).coerceIn(0.1f, 8f)
        val amp = (args.flt("amplitude") ?: 0.45f).coerceIn(0f, 1.5f)
        val damp = (args.flt("damping") ?: 0.45f).coerceIn(0.05f, 1f)
        val mb = args.flt("motion_blur_amount")?.coerceIn(0f, 1f)
        val spec = if (type == MotionBehaviorType.NONE) null else ProceduralMotionSpec(
            type = type,
            frequencyHz = freq,
            amplitude = amp,
            damping = damp
        )
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else c.copy(
                    proceduralMotion = spec,
                    motionBlurAmount = mb ?: c.motionBlurAmount
                )
            })
        }
        return "Applied motion behavior ${type.displayName} (freq=${freq}Hz, amp=$amp) to '$clipId'."
    }

    private fun runCreateNull(args: JsonObject): String {
        val name = args.str("name")?.ifBlank { "Null Rig" } ?: "Null Rig"
        val startMs = args.lng("start_ms")?.coerceAtLeast(0L) ?: 0L
        val durMs = args.lng("duration_ms")?.coerceAtLeast(300L) ?: 3000L
        val scale = (args.flt("scale") ?: 1f).coerceIn(0.1f, 4f)
        val ox = args.flt("offset_x") ?: 0f
        val oy = args.flt("offset_y") ?: 0f
        val mb = (args.flt("motion_blur_amount") ?: 0f).coerceIn(0f, 1f)
        val nullId = "null_${UUID.randomUUID().toString().take(8)}"

        host.updateProject { p ->
            val raw = TimelineClip(
                id = nullId,
                assetId = "null_controller",
                name = name,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = startMs,
                durationMs = durMs,
                sourceDurationMs = durMs,
                sourceWidth = p.width,
                sourceHeight = p.height,
                isNullController = true,
                motionBlurAmount = mb,
                transform = com.example.model.ClipTransform(offsetX = ox, offsetY = oy, scale = scale)
            )
            val (nextTracks, nextClips, _) = TimelineEngine.placeAtTimeWithAutoTrack(p.tracks, p.clips, raw)
            p.copy(tracks = nextTracks, clips = nextClips)
        }
        return "Created Null controller clipId=$nullId ('$name', ${startMs}..${startMs + durMs}ms)."
    }

    private fun runLinkParent(args: JsonObject): String {
        val childId = args.str("child_clip_id").orEmpty()
        val parentId = args.str("parent_clip_id")?.ifBlank { null }
        if (childId == parentId) return "Cannot parent a clip to itself."
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id == childId) c.copy(parentClipId = parentId) else c
            })
        }
        return if (parentId == null) "Unlinked parent for '$childId'." else "Linked '$childId' -> parent '$parentId'."
    }

    private fun runApplyEffect(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val typeRaw = args.str("effect_type").orEmpty()
        val fxType = EffectType.entries.firstOrNull { it.name.equals(typeRaw, true) }
            ?: return "Unknown effect_type '$typeRaw'."
        val p1 = (args.flt("intensity") ?: 0.55f).coerceIn(0f, 1f)
        val p2 = (args.flt("secondary_param") ?: 0.45f).coerceIn(0f, 1f)
        val p3 = (args.flt("tertiary_param") ?: 0.35f).coerceIn(0f, 1f)

        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val existing = c.effects.firstOrNull { it.type == fxType }
                    val nextEffects = if (existing != null) {
                        c.effects.map { e ->
                            if (e.id == existing.id) e.copy(enabled = true, intensity = p1, secondaryParam = p2, tertiaryParam = p3) else e
                        }
                    } else {
                        c.effects + ClipEffect(
                            type = fxType,
                            enabled = true,
                            intensity = p1,
                            secondaryParam = p2,
                            tertiaryParam = p3,
                            rangeStartMs = 0L,
                            rangeEndMs = c.durationMs.coerceAtLeast(300L)
                        )
                    }
                    c.copy(effects = nextEffects)
                }
            })
        }
        return "Applied ${fxType.displayName} (intensity=$p1) on '$clipId'."
    }

    private fun runAnimateEffectKeyframe(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val typeRaw = args.str("effect_type").orEmpty()
        val fxType = EffectType.entries.firstOrNull { it.name.equals(typeRaw, true) }
            ?: return "Unknown effect_type '$typeRaw'."
        val offsetMs = (args.lng("offset_ms") ?: 0L).coerceAtLeast(0L)
        val intensity = (args.flt("intensity") ?: 0.5f).coerceIn(0f, 1f)

        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val clampedOff = offsetMs.coerceIn(0L, c.durationMs)
                    val target = c.effects.firstOrNull { it.type == fxType }
                        ?: ClipEffect(type = fxType, enabled = true, intensity = intensity, rangeEndMs = c.durationMs)
                    val nextKfs = (target.keyframes.filterNot { kotlin.math.abs(it.timeOffsetMs - clampedOff) <= 40L } +
                        EffectKeyframe(timeOffsetMs = clampedOff, intensity = intensity, ease = KeyframeEase.SMOOTH)).sortedBy { it.timeOffsetMs }
                    val updatedEff = target.copy(keyframes = nextKfs)
                    val nextList = if (c.effects.any { it.id == target.id }) {
                        c.effects.map { if (it.id == target.id) updatedEff else it }
                    } else c.effects + updatedEff
                    c.copy(effects = nextList)
                }
            })
        }
        return "Keyframed ${fxType.displayName}=$intensity at ${offsetMs}ms on '$clipId'."
    }

    private fun runSetMask(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val maskType = MaskType.entries.firstOrNull { it.name.equals(args.str("mask_type").orEmpty(), true) } ?: MaskType.RECTANGLE
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val mask = ClipMask(
                        type = maskType,
                        enabled = true,
                        inverted = args.bool("inverted") ?: false,
                        centerX = (args.flt("center_x") ?: 0.5f).coerceIn(0f, 1f),
                        centerY = (args.flt("center_y") ?: 0.5f).coerceIn(0f, 1f),
                        width = (args.flt("width") ?: 0.65f).coerceIn(0.05f, 1f),
                        height = (args.flt("height") ?: 0.65f).coerceIn(0.05f, 1f),
                        feather = (args.flt("feather") ?: 0.1f).coerceIn(0f, 0.5f),
                        cornerRadius = (args.flt("corner_radius") ?: 0.12f).coerceIn(0f, 0.5f),
                        rangeStartMs = 0L,
                        rangeEndMs = c.durationMs.coerceAtLeast(300L)
                    )
                    c.copy(masks = listOf(mask))
                }
            })
        }
        return "Applied ${maskType.displayName} mask to '$clipId'."
    }

    private fun runSetColorGrade(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val g = c.colorGrade
                    val nextTemp = args.flt("temp")?.coerceIn(-1f, 1f) ?: g.temp
                    val liftShift = if (nextTemp > 0.1f) WheelGrade(hueX = 0.04f, hueY = -0.03f, luma = 0f) else g.lift
                    c.copy(
                        colorGrade = g.copy(
                            exposure = args.flt("exposure")?.coerceIn(-1.5f, 1.5f) ?: g.exposure,
                            contrast = args.flt("contrast")?.coerceIn(0.4f, 2f) ?: g.contrast,
                            temp = nextTemp,
                            tint = args.flt("tint")?.coerceIn(-1f, 1f) ?: g.tint,
                            saturation = args.flt("saturation")?.coerceIn(0f, 100f) ?: g.saturation,
                            shadows = args.flt("shadows")?.coerceIn(-1f, 1f) ?: g.shadows,
                            highlights = args.flt("highlights")?.coerceIn(-1f, 1f) ?: g.highlights,
                            lift = liftShift
                        )
                    )
                }
            })
        }
        return "Updated color grade on '$clipId'."
    }

    private fun runGenerateCaptions(args: JsonObject): String {
        val proj = host.currentProject()
        val preset = args.str("preset")?.let { raw ->
            CaptionStylePreset.entries.firstOrNull { it.name.equals(raw, true) }
        } ?: CaptionStylePreset.IMAN_CARD
        val offsetY = (args.flt("offset_y") ?: 0.28f).coerceIn(-0.45f, 0.45f)
        val textScale = (args.flt("text_scale") ?: 1.15f).coerceIn(0.5f, 2.2f)
        val sourceClipId = args.str("source_clip_id")
        val explicitText = args.str("text").orEmpty().trim()
        val doc = sourceClipId?.let { id -> proj.transcripts.firstOrNull { it.sourceClipId == id } }

        val createdClips = ArrayList<TimelineClip>()
        if (doc != null && doc.words.any { !it.isDeleted } && explicitText.isBlank()) {
            val kept = doc.words.filter { !it.isDeleted }
            val chunkSize = if (preset == CaptionStylePreset.BEAST_BURST || preset == CaptionStylePreset.HORMOZI_BOLD) 3 else 5
            kept.chunked(chunkSize).forEach { chunk ->
                val s = chunk.first().startMs
                val e = chunk.last().endMs.coerceAtLeast(s + 350L)
                val lineText = chunk.joinToString(" ") { it.text }
                val dur = (e - s).coerceAtLeast(350L)
                createdClips += TimelineClip(
                    assetId = "cap-${UUID.randomUUID().toString().take(6)}",
                    name = lineText,
                    uriString = "",
                    type = MediaType.CAPTION,
                    trackId = "T1",
                    startTimeMs = s,
                    durationMs = dur,
                    sourceDurationMs = dur,
                    sourceWidth = proj.width,
                    sourceHeight = proj.height,
                    textContent = lineText,
                    textScale = textScale,
                    textStylePreset = preset,
                    wordTimings = SrtParserAndFontEngine.computeWordTimings(lineText, dur),
                    transform = com.example.model.ClipTransform(offsetY = offsetY),
                    proceduralMotion = ProceduralMotionSpec(MotionBehaviorType.SPRING_POP, 1.5f, 0.3f)
                )
            }
        } else {
            val srcClip = sourceClipId?.let { id -> proj.clips.firstOrNull { it.id == id } }
            val startMs = args.lng("start_ms") ?: srcClip?.startTimeMs ?: 0L
            val endMs = args.lng("end_ms") ?: srcClip?.endTimeMs ?: (startMs + 3000L)
            val text = explicitText.ifBlank { "Key insight" }
            val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
            val chunks = words.chunked(3).ifEmpty { listOf(listOf(text)) }
            val totalSpan = (endMs - startMs).coerceAtLeast(chunks.size * 450L)
            val slice = totalSpan / chunks.size
            chunks.forEachIndexed { idx, chunk ->
                val s = startMs + idx * slice
                val dur = slice.coerceAtLeast(350L)
                val lineText = chunk.joinToString(" ")
                createdClips += TimelineClip(
                    assetId = "cap-${UUID.randomUUID().toString().take(6)}",
                    name = lineText,
                    uriString = "",
                    type = MediaType.CAPTION,
                    trackId = "T1",
                    startTimeMs = s,
                    durationMs = dur,
                    sourceDurationMs = dur,
                    sourceWidth = proj.width,
                    sourceHeight = proj.height,
                    textContent = lineText,
                    textScale = textScale,
                    textStylePreset = preset,
                    wordTimings = SrtParserAndFontEngine.computeWordTimings(lineText, dur),
                    transform = com.example.model.ClipTransform(offsetY = offsetY),
                    proceduralMotion = ProceduralMotionSpec(MotionBehaviorType.SPRING_POP, 1.5f, 0.25f)
                )
            }
        }

        host.updateProject { p ->
            var tracks = p.tracks
            var clips = p.clips
            createdClips.forEach { cap ->
                val placed = TimelineEngine.placeAtTimeWithAutoTrack(tracks, clips, cap)
                tracks = placed.first
                clips = placed.second
            }
            p.copy(tracks = tracks, clips = clips)
        }
        return "Generated ${createdClips.size} kinetic caption clip(s) with preset ${preset.displayName}."
    }

    private fun runCreateMotionCard(args: JsonObject): String {
        val title = args.str("title").orEmpty().ifBlank { "KEY POINT" }
        val startMs = args.lng("start_ms")?.coerceAtLeast(0L) ?: 0L
        val durMs = args.lng("duration_ms")?.coerceAtLeast(300L) ?: 2400L
        val preset = args.str("preset")?.let { raw ->
            CaptionStylePreset.entries.firstOrNull { it.name.equals(raw, true) }
        } ?: CaptionStylePreset.IMAN_CARD
        val ox = args.flt("offset_x") ?: 0f
        val oy = args.flt("offset_y") ?: 0f
        val sc = (args.flt("scale") ?: 1.1f).coerceIn(0.4f, 3f)
        val behavior = (args.str("behavior") ?: args.str("motion_behavior"))?.let { raw ->
            MotionBehaviorType.entries.firstOrNull { it.name.equals(raw, true) }
        } ?: MotionBehaviorType.CARD_TILT_3D
        val cardId = "card_${UUID.randomUUID().toString().take(8)}"

        host.updateProject { p ->
            val raw = TimelineClip(
                id = cardId,
                assetId = "motion_card",
                name = title.take(24),
                uriString = "",
                type = MediaType.TEXT,
                trackId = "T1",
                startTimeMs = startMs,
                durationMs = durMs,
                sourceDurationMs = durMs,
                sourceWidth = p.width,
                sourceHeight = p.height,
                textContent = title,
                textScale = sc,
                textStylePreset = preset,
                wordTimings = SrtParserAndFontEngine.computeWordTimings(title, durMs),
                transform = com.example.model.ClipTransform(offsetX = ox, offsetY = oy, scale = 1f),
                proceduralMotion = ProceduralMotionSpec(behavior, frequencyHz = 1.1f, amplitude = 0.45f),
                motionBlurAmount = 0.45f,
                transitionIn = ClipTransition(type = GLTransitionType.POP_IN, durationMs = 240L)
            )
            val (nextTracks, nextClips, _) = TimelineEngine.placeAtTimeWithAutoTrack(p.tracks, p.clips, raw)
            p.copy(tracks = nextTracks, clips = nextClips)
        }
        return "Created Motion Card clipId=$cardId ('$title', ${preset.displayName}, ${behavior.displayName}) at ${startMs}..${startMs + durMs}ms."
    }

    private fun runCreateShapeLayer(args: JsonObject): String {
        val shapeType = args.str("shape_type")?.let { raw ->
            ShapeType.entries.firstOrNull { it.name.equals(raw, true) }
        } ?: ShapeType.ROUNDED_RECT
        val startMs = args.lng("start_ms")?.coerceAtLeast(0L) ?: 0L
        val durMs = args.lng("duration_ms")?.coerceAtLeast(300L) ?: 2400L
        val fillHex = parseHexColor(args.str("fill_hex"), 0xFF14161D)
        val strokeHex = parseHexColor(args.str("stroke_hex"), 0xFFFF9100)
        val wFrac = (args.flt("width_fraction") ?: 0.52f).coerceIn(0.05f, 0.98f)
        val hFrac = (args.flt("height_fraction") ?: 0.24f).coerceIn(0.02f, 0.98f)
        val ox = args.flt("offset_x") ?: 0f
        val oy = args.flt("offset_y") ?: 0f
        val behavior = args.str("behavior")?.let { raw ->
            MotionBehaviorType.entries.firstOrNull { it.name.equals(raw, true) }
        }
        val shapeId = "shape_${UUID.randomUUID().toString().take(8)}"

        host.updateProject { p ->
            val raw = TimelineClip(
                id = shapeId,
                assetId = "shape_${shapeType.name}",
                name = shapeType.displayName,
                uriString = "",
                type = MediaType.SHAPE,
                trackId = "S1",
                startTimeMs = startMs,
                durationMs = durMs,
                sourceDurationMs = durMs,
                sourceWidth = p.width,
                sourceHeight = p.height,
                shapeSpec = ClipShapeSpec(
                    type = shapeType,
                    fillColorHex = fillHex,
                    strokeColorHex = strokeHex,
                    widthFraction = wFrac,
                    heightFraction = hFrac
                ),
                transform = com.example.model.ClipTransform(offsetX = ox, offsetY = oy),
                proceduralMotion = behavior?.let { ProceduralMotionSpec(it, 1.2f, 0.4f) }
            )
            val (nextTracks, nextClips, _) = TimelineEngine.placeAtTimeWithAutoTrack(p.tracks, p.clips, raw)
            p.copy(tracks = nextTracks, clips = nextClips)
        }
        return "Created Shape layer clipId=$shapeId (${shapeType.displayName}) at ${startMs}..${startMs + durMs}ms."
    }

    private fun runMixAudio(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        val voiceClarity = args.bool("voice_clarity") ?: false
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    var nextEffects = c.effects
                    if (voiceClarity) {
                        if (nextEffects.none { it.type == EffectType.VOICE_ISOLATION }) {
                            nextEffects = nextEffects + ClipEffect(type = EffectType.VOICE_ISOLATION, intensity = 0.65f, rangeEndMs = c.durationMs)
                        }
                        if (nextEffects.none { it.type == EffectType.COMPRESSOR }) {
                            nextEffects = nextEffects + ClipEffect(type = EffectType.COMPRESSOR, intensity = 0.55f, secondaryParam = 0.45f, rangeEndMs = c.durationMs)
                        }
                    }
                    c.copy(
                        volume = args.flt("volume")?.coerceIn(0f, 2f) ?: c.volume,
                        fadeInMs = args.lng("fade_in_ms")?.coerceAtLeast(0L) ?: c.fadeInMs,
                        fadeOutMs = args.lng("fade_out_ms")?.coerceAtLeast(0L) ?: c.fadeOutMs,
                        pan = args.flt("pan")?.coerceIn(-1f, 1f) ?: c.pan,
                        muted = args.bool("muted") ?: c.muted,
                        effects = nextEffects
                    )
                }
            })
        }
        return "Updated audio mix for '$clipId' (voiceClarity=$voiceClarity)."
    }

    private fun runConfigureCamera3D(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        var updated = false
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val base = c.camera3D ?: Camera3DSpec()
                    val next = base.copy(
                        apertureFStop = args.flt("aperture_fstop") ?: base.apertureFStop,
                        focusDistance = args.flt("focus_distance_m") ?: base.focusDistance,
                        dofEnabled = args.bool("dof_enabled") ?: (if (args.flt("aperture_fstop") != null) true else base.dofEnabled),
                        focalLengthMm = args.flt("focal_length_mm") ?: base.focalLengthMm,
                        sensorHeightMm = args.flt("sensor_height_mm") ?: base.sensorHeightMm,
                        exposureEv = args.flt("exposure_ev") ?: base.exposureEv,
                        vignetteStrength = args.flt("vignette_strength") ?: base.vignetteStrength,
                        targetX = args.flt("target_x") ?: base.targetX,
                        targetY = args.flt("target_y") ?: base.targetY,
                        targetZ = args.flt("target_z") ?: base.targetZ
                    )
                    updated = true
                    c.copy(camera3D = next)
                }
            })
        }
        return if (updated) "Configured 3D camera '$clipId'." else "Clip '$clipId' not found."
    }

    private fun runConfigureExtrude3D(args: JsonObject): String {
        val clipId = args.str("clip_id").orEmpty()
        var updated = false
        val hexParsed = args.str("side_color_hex")?.let { parseHexColor(it, 0xFF94A3B8) }
        host.updateProject { p ->
            p.copy(clips = p.clips.map { c ->
                if (c.id != clipId) c else {
                    val base = c.extrude3D ?: Extrude3DSpec()
                    val next = base.copy(
                        enabled = args.bool("enabled") ?: true,
                        depth = args.flt("depth") ?: base.depth,
                        bevel = args.flt("bevel") ?: base.bevel,
                        shadeSmooth = args.bool("shade_smooth") ?: base.shadeSmooth,
                        matchFrontColor = args.bool("match_front_color") ?: base.matchFrontColor,
                        sideColorHex = hexParsed ?: base.sideColorHex,
                        castShadows = args.bool("cast_shadows") ?: base.castShadows,
                        metallic = args.flt("metallic") ?: base.metallic,
                        roughness = args.flt("roughness") ?: base.roughness
                    )
                    updated = true
                    c.copy(extrude3D = next)
                }
            })
        }
        return if (updated) "Configured 3D extrusion on clip '$clipId'." else "Clip '$clipId' not found."
    }

    private suspend fun runSpawnSubAgent(call: LlmToolCall, subAgentDepth: Int): LlmToolResult {
        if (subAgentDepth > 0 || spawnSubAgentHandler == null) {
            return LlmToolResult(call.id, call.name, "Nested sub-agent spawning is disabled at depth $subAgentDepth.")
        }
        val role = SubAgentRole.fromId(call.arguments.str("role").orEmpty())
            ?: return LlmToolResult(call.id, call.name, "Unknown sub-agent role. Use script_cutter, motion_designer, or sound_mixer.")
        val task = call.arguments.str("task").orEmpty().ifBlank { "Polish the timeline." }
        val clipId = call.arguments.str("target_clip_id")
        val subOut = spawnSubAgentHandler.invoke(role, task, clipId)
        return LlmToolResult(call.id, call.name, "[SubAgent ${role.displayName}] ${subOut.summary}")
    }

    private fun parseHexColor(raw: String?, fallback: Long): Long {
        if (raw.isNullOrBlank()) return fallback
        val cleaned = raw.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
        val parsed = cleaned.toLongOrNull(16) ?: return fallback
        return if (cleaned.length <= 6) (0xFF000000L or parsed) else parsed
    }

    private fun def(
        name: String,
        description: String,
        props: Map<String, JsonObject> = emptyMap(),
        required: List<String> = emptyList()
    ): LlmToolDefinition = LlmToolDefinition(
        name = name,
        description = description,
        parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                props.forEach { (k, v) -> put(k, v) }
            })
            if (required.isNotEmpty()) {
                put("required", buildJsonArray { required.forEach { add(JsonPrimitive(it)) } })
            }
        }
    )

    private fun strProp(desc: String): JsonObject = buildJsonObject {
        put("type", "string")
        put("description", desc)
    }

    private fun numProp(desc: String): JsonObject = buildJsonObject {
        put("type", "number")
        put("description", desc)
    }

    private fun boolProp(desc: String): JsonObject = buildJsonObject {
        put("type", "boolean")
        put("description", desc)
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.flt(key: String): Float? =
        (this[key] as? JsonPrimitive)?.floatOrNull

    private fun JsonObject.lng(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull ?: (this[key] as? JsonPrimitive)?.floatOrNull?.toLong()

    private fun JsonObject.int(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull
}
