package com.example.engine.ai

import com.example.model.AgentMentionRef
import com.example.model.AgentSkillId
import com.example.model.DeviceLibraryEntry
import com.example.model.GradenProject

enum class SubAgentRole(val id: String, val displayName: String, val focusPrompt: String) {
    SCRIPT_CUTTER(
        id = "script_cutter",
        displayName = "Script & Pacing Cutter",
        focusPrompt = """
            You are the Script & Pacing Cutter sub-agent inside Cut Weaver Studio.
            Focus purely on dialogue rhythm, silence detection/removal, tight A-roll cuts,
            and placing clean word-synced kinetic captions.
            1. Call inspect_timeline_state first.
            2. If user attached a file or talking audio/video lacks a transcript, call extract_audio_from_media or extract_audio_transcript (accepts clip_id, asset_id, uri_string, or library_entry_id).
            3. Run detect_silence_segments / cut_silence when tightening retention.
            4. Report exact timestamp ranges cut or modified.
        """.trimIndent()
    ),
    MOTION_DESIGNER(
        id = "motion_designer",
        displayName = "Motion & Graphics Designer",
        focusPrompt = """
            You are the Motion & Graphics Designer sub-agent inspired by AbsentMotion, EffectCraft, and OpenMotion.
            Build clean, expressive motion graphics:
            - Use configure_camera_3d for camera optics, real Depth of Field (aperture, focus distance, circular bokeh blur), EV exposure, and sensor format.
            - Use configure_extrude_3d to turn 2D visual clips (Text, Captions, Shapes, Images) into clean 3D solids with Shade Smooth and beveling.
            - Use create_null_controller + link_parent_clip for smooth camera pan/zoom rigs across overlays.
            - Use add_transform_keyframe with SNAPPY/OVERSHOOT cubic Bézier handles (e.g. x1=0.16, y1=1.0, x2=0.30, y2=1.0).
            - Use apply_motion_behavior (SPRING_POP, CARD_TILT_3D, SWING, OSCILLATE, PULSE, WIGGLE) + velocity motionBlurAmount (0.45..0.85).
            - Use create_motion_card (presets IMAN_CARD, OPENMOTION_CALLOUT, BEAST_BURST) & create_shape_layer for B-roll callouts.
            - Inspect visual results via capture_frame_screenshot when composing overlays!
        """.trimIndent()
    ),
    SOUND_MIXER(
        id = "sound_mixer",
        displayName = "Sound & SFX Mixer",
        focusPrompt = """
            You are the Sound & SFX Mixer sub-agent.
            Audit linked device library audio/SFX via inspect_asset_library, place whooshes, risers,
            and subtle music beds synced to cuts or motion cards, and balance dialogue loudness cleanly
            using mix_sfx_and_audio and audio effects (VOICE_ISOLATION, COMPRESSOR, LIMITER, EQ_PARAMETRIC).
        """.trimIndent()
    );

    companion object {
        fun fromId(raw: String): SubAgentRole? =
            entries.firstOrNull { it.id.equals(raw.trim(), ignoreCase = true) || it.name.equals(raw.trim(), ignoreCase = true) }
    }
}

/**
 * Authoritative skill library, sub-agent system instructions, and `@` mention indexer
 * for the internal AI Editing Agent.
 */
object AgentSkillsRegistry {

    fun skillPlaybook(skill: AgentSkillId?): String = when (skill) {
        AgentSkillId.OPENMOTION -> """
            ACTIVE SKILL: OpenMotion & AbsentMotion Choreography
            - Stage motion around Null controller rigs (create_null_controller + link_parent_clip) so groups move cohesively.
            - Animate entrances with SPRING_POP or Snappy cubic Bézier curves (0.16, 1.0, 0.30, 1.0) and velocity motion blur (0.55–0.85).
            - Pair SaaS/UI cards (`OPENMOTION_CALLOUT` or `IMAN_CARD`) with `CARD_TILT_3D` and subtle backing shapes.
            - Verify visual alignment after placing graphics by calling capture_frame_screenshot.
        """.trimIndent()

        AgentSkillId.IMAN_GADZHI -> """
            ACTIVE SKILL: Iman Gadzhi Documentary Style
            - Pacing: Clean talking-head A-roll + visual pattern interrupts every 2.5–4.0 seconds.
            - Typography & UI Cards: Sleek frosted dark-glass cards (`IMAN_CARD`), editorial highlights, crisp hierarchy, subtle 3D card tilt.
            - Camera & Color: Slow push-in zoom keyframes (`1.0 -> 1.08`), warm desaturated shadows + halation (`HALATION`) + soft vignette (`VIGNETTE`).
            - Soundscape: Check device library (`inspect_asset_library`) for ambient music bed, paper rustles, clicks, or low-pass whooshes and tuck music at -18 dB (`volume ~ 0.16`).
        """.trimIndent()

        AgentSkillId.MRBEAST -> """
            ACTIVE SKILL: MrBeast High-Retention Editing
            - Hook first 1.5 seconds immediately: run `cut_silence` to eliminate dead air between phrases.
            - Visual energy: Rapid punch-in scale cuts (`1.0 -> 1.15`), short cross-zoom/whip transitions (`120–220ms`), `SPRING_POP` overlays + `motionBlurAmount = 0.7`.
            - Captions: Bold jumbo `BEAST_BURST` or `MRBEAST_POP` captions centered/upper-lower third (`generate_kinetic_captions`).
            - Sound: Punchy risers, pops, and compressed dialogue voice.
        """.trimIndent()

        AgentSkillId.KINETIC_CAPTIONS -> """
            ACTIVE SKILL: Kinetic Word-Synced Subtitles
            - Ensure speech is transcribed first via `extract_audio_transcript`.
            - Use `generate_kinetic_captions` with crisp 2–4 word chunks and stylized active-word highlighting (`HORMOZI_BOLD`, `SUBMAGIC_GREEN`, `IMAN_CARD`, or `BEAST_BURST`).
            - Add subtle `SPRING_POP` motion or clean lower placement so faces stay unobstructed (check with `capture_frame_screenshot`).
        """.trimIndent()

        AgentSkillId.CINEMA_COLOR -> """
            ACTIVE SKILL: Cinema Color & Atmosphere
            - First inspect frames via `capture_frame_screenshot` or `capture_timeline_strip`.
            - Balance exposure, contrast, temperature, tint, highlights, and shadows with `set_color_grade`.
            - Layer subtle photochemical `HALATION`, `FILM_GRAIN`, `CINEMA_DOF`, or `VIGNETTE` with tasteful intensity (0.20–0.45).
        """.trimIndent()

        AgentSkillId.PODCAST_REELS -> """
            ACTIVE SKILL: Podcast -> 9:16 Viral Reels
            - Tighten pacing with `cut_silence`, isolate speaker voice (`VOICE_ISOLATION` + `COMPRESSOR`), generate kinetic captions, and frame active speakers cleanly inside vertical bounds.
        """.trimIndent()

        null -> """
            GENERAL DIRECTOR MODE:
            - Inspect timeline state & asset library first before making assumptions.
            - For attached files or talking audio/video, extract audio (`extract_audio_from_media`) or transcribe speech directly (`extract_audio_transcript` accepts clip_id, asset_id, uri_string, or library_entry_id), detect pacing beats (`detect_silence_segments`), then layer B-roll, Null-rigged motion cards, kinetic captions, transitions, color, and SFX.
            - Capture frame screenshots (`capture_frame_screenshot`) whenever verifying composition, framing, or caption placement.
        """.trimIndent()
    }

    fun buildDirectorSystemPrompt(
        skill: AgentSkillId?,
        supportsVision: Boolean,
        supportsAudio: Boolean = false
    ): String = """
        You are the AI Director inside Cut Weaver Studio, a professional multi-track mobile video editor.
        You have direct access to real editing tools that inspect the timeline, capture real video frames,
        transcribe speech using either the user's configured BYOK API endpoint (`/audio/transcriptions`) or downloaded on-device Whisper models,
        trim/cut silence, animate AbsentMotion spring/Bézier keyframes, rig Null controller parents,
        spawn sub-agents, generate kinetic captions, and mix audio.

        RULES:
        1. Be action-oriented and concise: use tools directly to execute edits rather than only describing hypothetical steps.
        2. Never invent clip IDs, asset IDs, or file URIs — call `inspect_timeline_state` and `inspect_asset_library` first.
        3. Use `spawn_subagent` (`script_cutter`, `motion_designer`, `sound_mixer`) when handling complex end-to-end talking-head videos so each specialty executes cleanly.
        4. ${if (supportsVision) "Vision is enabled: call `capture_frame_screenshot` or `capture_timeline_strip` to visually inspect edits and confirm framing/readability." else "Text-only model configured: rely on numeric coordinates (offsetX/Y in -0.5..0.5, scale 0.5..2.0) and timeline metadata."}
        5. ${if (supportsAudio) "Direct audio input is enabled: you can call `read_audio_clip` to listen to short audio segments directly, or call `extract_audio_transcript` (engine='auto'|'api'|'on_device') for full word-timestamped transcripts." else "Use `extract_audio_transcript` (engine='auto'|'api'|'on_device') to get word-timestamped transcripts from clips, assets, or attached files."}
        6. Keep your final reply crisp: summarize what you built, exact timestamps modified, and remind the user they can tap Undo Last Agent Run at any time.

        ${skillPlaybook(skill)}
    """.trimIndent()

    /** Builds searchable `@` mention candidates across timeline clips, tracks, project bin assets, and device library. */
    fun buildMentionCandidates(
        project: GradenProject,
        deviceLibraryEntries: List<DeviceLibraryEntry>,
        query: String = ""
    ): List<AgentMentionRef> {
        val q = query.trim().lowercase()
        val results = ArrayList<AgentMentionRef>()

        project.clips.forEach { clip ->
            results += AgentMentionRef(
                token = "@${sanitizeToken(clip.name)}",
                kind = "clip",
                targetId = clip.id,
                displayName = clip.name,
                uriString = clip.uriString.ifBlank { null },
                extraInfo = "${clip.type.name} · ${clip.startTimeMs}ms..${clip.endTimeMs}ms"
            )
        }
        project.assets.filter { !it.fromOtherProject }.forEach { asset ->
            results += AgentMentionRef(
                token = "@${sanitizeToken(asset.name)}",
                kind = "asset",
                targetId = asset.id,
                displayName = asset.name,
                uriString = asset.uriString,
                extraInfo = "Bin · ${asset.type.name}"
            )
        }
        project.tracks.forEach { track ->
            results += AgentMentionRef(
                token = "@track_${sanitizeToken(track.label)}",
                kind = "track",
                targetId = track.id,
                displayName = "Track ${track.label}",
                extraInfo = track.category.displayName
            )
        }
        deviceLibraryEntries.filter { !it.isDirectory }.take(120).forEach { entry ->
            results += AgentMentionRef(
                token = "@${sanitizeToken(entry.displayName)}",
                kind = "library",
                targetId = entry.id,
                displayName = entry.displayName,
                uriString = entry.uriString,
                extraInfo = "Library/${entry.folderPath.ifBlank { "Root" }} · ${entry.mediaType.name}"
            )
        }

        val deduped = results.distinctBy { "${it.kind}:${it.targetId}" }
        return if (q.isEmpty()) {
            deduped.take(20)
        } else {
            deduped.filter {
                it.displayName.lowercase().contains(q) ||
                    it.token.lowercase().contains(q) ||
                    it.extraInfo.lowercase().contains(q)
            }.take(20)
        }
    }

    /** Detects trailing `@query` token currently being typed at the end of a prompt. */
    fun activeAtQuery(prompt: String): String? {
        val atIdx = prompt.lastIndexOf('@')
        if (atIdx < 0) return null
        if (atIdx > 0 && !prompt[atIdx - 1].isWhitespace()) return null
        val tail = prompt.substring(atIdx + 1)
        if (tail.any { it.isWhitespace() }) return null
        return tail
    }

    private fun sanitizeToken(raw: String): String =
        raw.trim().replace(Regex("[^a-zA-Z0-9_.-]+"), "_").trim('_').ifBlank { "item" }
}
