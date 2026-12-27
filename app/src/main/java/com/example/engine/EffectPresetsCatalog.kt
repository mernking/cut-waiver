package com.example.engine

import com.example.model.ClipEffect
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.WheelGrade
import java.util.UUID

enum class EffectPresetCategory(val label: String) {
    ALL("All"),
    RETRO("Retro"),
    GLITCH("Glitch"),
    GLOW("Glow"),
    BLUR("Blur"),
    NEON("Neon"),
    COMIC("Comic"),
    DREAM("Dream"),
    FILM("Film")
}

data class EffectPresetEffectSpec(
    val type: EffectType,
    val intensity: Float,
    val param1: Float = intensity,
    val param2: Float = 0.5f,
    val param3: Float = 0.5f
)

enum class PreviewRenderMode {
    STANDARD,
    RGB_SPLIT,
    VHS_GLITCH,
    PIXELATE,
    MIRROR_SPLIT,
    RADIAL_ZOOM,
    DOF_SPOT,
    SOFT_BLUR,
    COMIC_HALFTONE,
    MANGA_INK,
    DUOTONE_NEON,
    LETTERBOX_FILM,
    LIGHT_LEAK
}

data class EffectPresetPreviewStyle(
    val mode: PreviewRenderMode = PreviewRenderMode.STANDARD,
    val tintHex: Long = 0x00000000L,
    val tintAlpha: Float = 0f,
    val secondaryTintHex: Long = 0x00000000L,
    val secondaryTintAlpha: Float = 0f,
    val saturation: Float = 1f,
    val contrast: Float = 1f,
    val brightness: Float = 0f,
    val rGain: Float = 1f,
    val gGain: Float = 1f,
    val bGain: Float = 1f,
    val glowAlpha: Float = 0f,
    val glowColorHex: Long = 0xFFFFE0B2L,
    val vignetteAlpha: Float = 0f,
    val hasScanlines: Boolean = false,
    val hasRgbSplit: Boolean = false,
    val hasGrain: Boolean = false,
    val hasPixelate: Boolean = false,
    val hasBlurHint: Boolean = false,
    val hasEdgeLines: Boolean = false,
    val hasLetterbox: Boolean = false,
    val pixelBlocks: Int = 18,
    val useAltPreviewImage: Boolean = false
)

data class VisualEffectPreset(
    val id: String,
    val name: String,
    val category: EffectPresetCategory,
    val badge: String,
    val effects: List<EffectPresetEffectSpec>,
    val preview: EffectPresetPreviewStyle,
    val optionalGrade: ColorGrade? = null
) {
    fun buildEffectsForClip(durationMs: Long): List<ClipEffect> {
        val safeDur = durationMs.coerceAtLeast(150L)
        return effects.map { spec ->
            ClipEffect(
                id = UUID.randomUUID().toString(),
                type = spec.type,
                enabled = true,
                intensity = spec.intensity.coerceIn(0f, 1f),
                secondaryParam = spec.param2.coerceIn(0f, 1f),
                tertiaryParam = spec.param3.coerceIn(0f, 1f),
                rangeStartMs = 0L,
                rangeEndMs = safeDur,
                presetName = name
            )
        }
    }
}

/**
 * Curated CapCut & VN-inspired visual effect preset catalog across constant categories.
 * Every preset pairs a visually unmistakable card treatment with distinct GLSL effect stacks
 * and matching ColorGrade parameters so applying a preset transforms the clip accurately.
 */
object EffectPresetsCatalog {

    val allPresets: List<VisualEffectPreset> = listOf(
        // ==================== RETRO ====================
        VisualEffectPreset(
            id = "vhs_tape",
            name = "VHS '94",
            category = EffectPresetCategory.RETRO,
            badge = "VHS",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLITCH_VHS, 0.72f, 0.72f, 0.58f, 0.72f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.55f, 0.55f, 0.65f, 0.35f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.48f, 0.48f, 0.45f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.VHS_GLITCH,
                tintHex = 0xFF7B4B2AL, tintAlpha = 0.24f,
                saturation = 0.78f, contrast = 1.1f, rGain = 1.08f, gGain = 0.96f, bGain = 0.86f,
                hasScanlines = true, hasRgbSplit = true, hasGrain = true, vignetteAlpha = 0.55f
            ),
            optionalGrade = ColorGrade(saturation = 38f, contrast = 1.08f, temp = 12f, shadows = 8f)
        ),
        VisualEffectPreset(
            id = "dv_cam_98",
            name = "DV Cam '98",
            category = EffectPresetCategory.RETRO,
            badge = "DV",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.42f, 0.42f, 0.2f, 0.4f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.42f, 0.42f, 0.4f, 0.4f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.55f, 0.55f, 0.65f, 0.2f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                tintHex = 0xFF1E5B70L, tintAlpha = 0.26f,
                saturation = 0.72f, contrast = 1.22f, rGain = 0.88f, gGain = 1.04f, bGain = 1.18f,
                hasScanlines = true, hasGrain = true, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(saturation = 36f, contrast = 1.18f, temp = -18f, tint = 8f)
        ),
        VisualEffectPreset(
            id = "super_8_gold",
            name = "Super 8 Amber",
            category = EffectPresetCategory.RETRO,
            badge = "8mm",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.46f, 0.46f, 0.42f, 0.88f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.74f, 0.74f, 0.82f, 0.2f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.72f, 0.72f, 0.34f, 0.42f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LIGHT_LEAK,
                tintHex = 0xFFD47B1AL, tintAlpha = 0.34f,
                secondaryTintHex = 0xFFFFAB40L, secondaryTintAlpha = 0.36f,
                saturation = 0.92f, contrast = 1.14f, rGain = 1.22f, gGain = 0.98f, bGain = 0.68f,
                glowAlpha = 0.45f, glowColorHex = 0xFFFFB74DL, hasGrain = true, vignetteAlpha = 0.72f
            ),
            optionalGrade = ColorGrade(
                contrast = 1.12f, saturation = 44f, temp = 34f,
                lift = WheelGrade(hueX = 0.08f, hueY = -0.06f, luma = 0.04f),
                gain = WheelGrade(hueX = 0.16f, hueY = -0.10f, luma = 0.04f)
            )
        ),
        VisualEffectPreset(
            id = "sepia_archive",
            name = "Sepia Archive",
            category = EffectPresetCategory.RETRO,
            badge = "Old",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.62f, 0.62f, 0.58f, 0.5f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.68f, 0.68f, 0.4f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                tintHex = 0xFF704214L, tintAlpha = 0.42f,
                saturation = 0.18f, contrast = 1.18f, rGain = 1.2f, gGain = 1.0f, bGain = 0.72f,
                hasGrain = true, vignetteAlpha = 0.75f, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(saturation = 14f, contrast = 1.16f, temp = 42f, shadows = -10f)
        ),

        // ==================== GLITCH ====================
        VisualEffectPreset(
            id = "rgb_split",
            name = "RGB Split",
            category = EffectPresetCategory.GLITCH,
            badge = "RGB",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.92f, 0.92f, 0.04f, 0.2f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.48f, 0.48f, 0.5f, 0.25f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.RGB_SPLIT,
                contrast = 1.24f, saturation = 1.32f, hasRgbSplit = true, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(contrast = 1.16f, saturation = 60f)
        ),
        VisualEffectPreset(
            id = "data_glitch",
            name = "Signal Tear",
            category = EffectPresetCategory.GLITCH,
            badge = "ERR",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLITCH_VHS, 0.96f, 0.96f, 0.85f, 0.9f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.76f, 0.76f, 0.52f, 0.1f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.VHS_GLITCH,
                tintHex = 0xFF00E5FFL, tintAlpha = 0.24f,
                secondaryTintHex = 0xFFFF1744L, secondaryTintAlpha = 0.18f,
                contrast = 1.3f, saturation = 1.35f, hasScanlines = true, hasRgbSplit = true
            ),
            optionalGrade = ColorGrade(contrast = 1.22f, saturation = 58f, temp = -22f)
        ),
        VisualEffectPreset(
            id = "pixel_mosaic",
            name = "Arcade 8-Bit",
            category = EffectPresetCategory.GLITCH,
            badge = "8Bit",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.PIXELATE, 0.72f, 0.72f, 0.75f, 0.95f),
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.52f, 0.52f, 0.08f, 0.6f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.PIXELATE, pixelBlocks = 14,
                saturation = 1.45f, contrast = 1.25f, hasPixelate = true, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(saturation = 66f, contrast = 1.18f)
        ),

        // ==================== GLOW ====================
        VisualEffectPreset(
            id = "highlight_bloom",
            name = "Soft Bloom",
            category = EffectPresetCategory.GLOW,
            badge = "Pro",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.78f, 0.78f, 0.36f, 0.2f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.2f, 0.2f, 0.65f, 0.7f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                brightness = 0.14f, contrast = 0.92f, saturation = 1.12f,
                glowAlpha = 0.68f, glowColorHex = 0xFFFFFFFFL, vignetteAlpha = 0.22f
            ),
            optionalGrade = ColorGrade(exposure = 14f, highlights = 22f, contrast = 0.96f)
        ),
        VisualEffectPreset(
            id = "film_halation",
            name = "Red Halation",
            category = EffectPresetCategory.GLOW,
            badge = "Cine",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.85f, 0.85f, 0.32f, 1.0f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.36f, 0.36f, 0.5f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LIGHT_LEAK,
                tintHex = 0xFFD84315L, tintAlpha = 0.28f,
                secondaryTintHex = 0xFFFF3D00L, secondaryTintAlpha = 0.38f,
                rGain = 1.28f, gGain = 0.9f, bGain = 0.82f, contrast = 1.16f,
                glowAlpha = 0.62f, glowColorHex = 0xFFFF5722L, hasGrain = true, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(
                temp = 24f, contrast = 1.12f,
                gain = WheelGrade(hueX = 0.22f, hueY = -0.10f, luma = 0.04f)
            )
        ),
        VisualEffectPreset(
            id = "golden_aura",
            name = "Golden Hour",
            category = EffectPresetCategory.GLOW,
            badge = "Gold",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.82f, 0.82f, 0.48f, 0.92f),
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.32f, 0.32f, 0.55f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                tintHex = 0xFFFFA000L, tintAlpha = 0.32f,
                saturation = 1.32f, brightness = 0.08f, rGain = 1.22f, gGain = 1.06f, bGain = 0.72f,
                glowAlpha = 0.66f, glowColorHex = 0xFFFFD54FL
            ),
            optionalGrade = ColorGrade(temp = 36f, saturation = 62f, exposure = 8f)
        ),

        // ==================== BLUR ====================
        VisualEffectPreset(
            id = "cinema_dof",
            name = "Cinema DOF",
            category = EffectPresetCategory.BLUR,
            badge = "f/1.4",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.88f, 0.88f, 0.38f, 0.6f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.42f, 0.42f, 0.5f, 0.65f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.DOF_SPOT,
                contrast = 1.12f, saturation = 1.05f, hasBlurHint = true, vignetteAlpha = 0.48f
            )
        ),
        VisualEffectPreset(
            id = "radial_speed",
            name = "Zoom Blur",
            category = EffectPresetCategory.BLUR,
            badge = "Fast",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.RADIAL_BLUR, 0.88f, 0.88f, 0.28f, 0.7f),
                EffectPresetEffectSpec(EffectType.ZOOM_DRIFT, 0.45f, 0.45f, 0.5f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.RADIAL_ZOOM,
                contrast = 1.18f, saturation = 1.15f, hasBlurHint = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "drift_motion",
            name = "Gaussian Soft",
            category = EffectPresetCategory.BLUR,
            badge = "Blur",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.DRIFT_BLUR, 0.82f, 0.82f, 0.75f, 0.9f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.SOFT_BLUR,
                brightness = 0.06f, contrast = 0.92f, hasBlurHint = true, glowAlpha = 0.28f
            )
        ),

        // ==================== NEON ====================
        VisualEffectPreset(
            id = "cyber_neon",
            name = "Cyberpunk",
            category = EffectPresetCategory.NEON,
            badge = "Neon",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.84f, 0.84f, 0.34f, 0.35f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.58f, 0.58f, 0.1f, 0.45f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.52f, 0.52f, 0.4f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.DUOTONE_NEON,
                tintHex = 0xFFAA00FFL, tintAlpha = 0.36f,
                secondaryTintHex = 0xFF00E5FFL, secondaryTintAlpha = 0.34f,
                saturation = 1.55f, contrast = 1.32f, rGain = 1.12f, gGain = 0.78f, bGain = 1.35f,
                glowAlpha = 0.62f, glowColorHex = 0xFF00E5FFL, hasRgbSplit = true, vignetteAlpha = 0.55f
            ),
            optionalGrade = ColorGrade(
                saturation = 72f, contrast = 1.24f, temp = -28f, tint = 34f,
                lift = WheelGrade(hueX = -0.18f, hueY = 0.22f, luma = -0.04f),
                gain = WheelGrade(hueX = 0.20f, hueY = 0.16f, luma = 0.05f)
            )
        ),
        VisualEffectPreset(
            id = "nightclub_flash",
            name = "Acid Pulse",
            category = EffectPresetCategory.NEON,
            badge = "Club",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.9f, 0.9f, 0.28f, 0.1f),
                EffectPresetEffectSpec(EffectType.RADIAL_BLUR, 0.46f, 0.46f, 0.42f, 0.6f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.DUOTONE_NEON,
                tintHex = 0xFFFF007FL, tintAlpha = 0.36f,
                secondaryTintHex = 0xFF2979FFL, secondaryTintAlpha = 0.34f,
                saturation = 1.5f, contrast = 1.28f, rGain = 1.3f, gGain = 0.72f, bGain = 1.26f,
                glowAlpha = 0.65f, glowColorHex = 0xFFFF4081L, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(saturation = 70f, contrast = 1.22f, tint = 40f, temp = -16f)
        ),
        VisualEffectPreset(
            id = "electric_mirror",
            name = "Mirror Prism",
            category = EffectPresetCategory.NEON,
            badge = "Sym",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.MIRROR_FLIP, 1.0f, 1.0f, 0.2f, 0.0f),
                EffectPresetEffectSpec(EffectType.GLOW, 0.56f, 0.56f, 0.42f, 0.2f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.MIRROR_SPLIT,
                tintHex = 0xFF00E5FFL, tintAlpha = 0.24f,
                saturation = 1.28f, contrast = 1.22f,
                glowAlpha = 0.38f, glowColorHex = 0xFF18FFFFL
            ),
            optionalGrade = ColorGrade(temp = -22f, contrast = 1.14f, saturation = 58f)
        ),

        // ==================== COMIC ====================
        VisualEffectPreset(
            id = "comic_pop",
            name = "Comic Pop",
            category = EffectPresetCategory.COMIC,
            badge = "Pop",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.78f, 0.78f, 0.85f, 0.9f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.8f, 0.8f, 0.65f, 0.15f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.COMIC_HALFTONE,
                saturation = 1.65f, contrast = 1.58f, hasEdgeLines = true, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(saturation = 76f, contrast = 1.28f)
        ),
        VisualEffectPreset(
            id = "manga_bw",
            name = "Manga Ink",
            category = EffectPresetCategory.COMIC,
            badge = "Ink",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.86f, 0.86f, 0.96f, 0.0f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.9f, 0.9f, 0.72f, 0.1f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.MANGA_INK,
                saturation = 0f, contrast = 1.85f, brightness = 0.06f, hasEdgeLines = true
            ),
            optionalGrade = ColorGrade(saturation = 0f, contrast = 1.48f, highlights = 18f, shadows = -22f)
        ),
        VisualEffectPreset(
            id = "retro_poster",
            name = "Duotone Poster",
            category = EffectPresetCategory.COMIC,
            badge = "Art",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.88f, 0.88f, 0.68f, 0.72f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.32f, 0.32f, 0.55f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.COMIC_HALFTONE,
                tintHex = 0xFFFF6D00L, tintAlpha = 0.28f,
                secondaryTintHex = 0xFF00B0FFL, secondaryTintAlpha = 0.24f,
                saturation = 1.4f, contrast = 1.62f, hasEdgeLines = true
            ),
            optionalGrade = ColorGrade(contrast = 1.32f, saturation = 68f, temp = 18f)
        ),

        // ==================== DREAM ====================
        VisualEffectPreset(
            id = "ethereal_haze",
            name = "Sakura Mist",
            category = EffectPresetCategory.DREAM,
            badge = "Soft",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.88f, 0.88f, 0.34f, 0.4f),
                EffectPresetEffectSpec(EffectType.DRIFT_BLUR, 0.36f, 0.36f, 0.48f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.SOFT_BLUR,
                tintHex = 0xFFF48FB1L, tintAlpha = 0.34f,
                brightness = 0.14f, contrast = 0.88f, saturation = 0.92f, rGain = 1.16f, gGain = 0.96f, bGain = 1.12f,
                glowAlpha = 0.72f, glowColorHex = 0xFFFCE4ECL, hasBlurHint = true
            ),
            optionalGrade = ColorGrade(exposure = 12f, tint = 28f, contrast = 0.9f, shadows = 18f)
        ),
        VisualEffectPreset(
            id = "pastel_veil",
            name = "Mint Cloud",
            category = EffectPresetCategory.DREAM,
            badge = "Air",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.72f, 0.72f, 0.42f, 0.1f),
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.36f, 0.36f, 0.45f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                tintHex = 0xFF4DD0E1L, tintAlpha = 0.3f,
                brightness = 0.14f, contrast = 0.88f, saturation = 0.86f, rGain = 0.86f, gGain = 1.12f, bGain = 1.16f,
                glowAlpha = 0.58f, glowColorHex = 0xFFE0F7FAL, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(temp = -22f, exposure = 12f, shadows = 20f, contrast = 0.92f)
        ),
        VisualEffectPreset(
            id = "violet_dream",
            name = "Lavender Fade",
            category = EffectPresetCategory.DREAM,
            badge = "Haze",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.76f, 0.76f, 0.38f, 0.25f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.28f, 0.28f, 0.35f, 0.6f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.SOFT_BLUR,
                tintHex = 0xFF9575CDL, tintAlpha = 0.36f,
                brightness = 0.1f, contrast = 0.9f, rGain = 1.05f, gGain = 0.88f, bGain = 1.24f,
                glowAlpha = 0.62f, glowColorHex = 0xFFEDE7F6L
            ),
            optionalGrade = ColorGrade(temp = -20f, tint = 24f, shadows = 16f, contrast = 0.92f)
        ),

        // ==================== FILM ====================
        VisualEffectPreset(
            id = "film_35mm",
            name = "35mm Cinema",
            category = EffectPresetCategory.FILM,
            badge = "2.39",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.44f, 0.44f, 0.58f, 0.42f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.52f, 0.52f, 0.44f, 0.58f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.34f, 0.34f, 0.4f, 0.3f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LETTERBOX_FILM,
                contrast = 1.18f, saturation = 0.88f, rGain = 1.06f, gGain = 1.02f, bGain = 0.92f,
                hasGrain = true, hasLetterbox = true, vignetteAlpha = 0.56f
            ),
            optionalGrade = ColorGrade(contrast = 1.16f, saturation = 44f, shadows = -10f, temp = 6f)
        ),
        VisualEffectPreset(
            id = "teal_orange",
            name = "Teal & Orange",
            category = EffectPresetCategory.FILM,
            badge = "LUT",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.46f, 0.46f, 0.45f, 0.62f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.42f, 0.42f, 0.48f, 0.3f),
                EffectPresetEffectSpec(EffectType.GLOW, 0.28f, 0.28f, 0.48f, 0.72f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.DUOTONE_NEON,
                tintHex = 0xFF00695CL, tintAlpha = 0.34f,
                secondaryTintHex = 0xFFFF6D00L, secondaryTintAlpha = 0.32f,
                contrast = 1.24f, saturation = 1.28f, rGain = 1.12f, gGain = 1.02f, bGain = 0.94f,
                glowAlpha = 0.32f, glowColorHex = 0xFFFFAB40L, vignetteAlpha = 0.55f, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(
                contrast = 1.2f, saturation = 60f, temp = 12f,
                lift = WheelGrade(hueX = -0.18f, hueY = 0.16f, luma = -0.04f),
                gain = WheelGrade(hueX = 0.22f, hueY = -0.12f, luma = 0.05f)
            )
        ),
        VisualEffectPreset(
            id = "noir_film",
            name = "Noir Contrast",
            category = EffectPresetCategory.FILM,
            badge = "B&W",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.54f, 0.54f, 0.6f, 0.3f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.76f, 0.76f, 0.34f, 0.52f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LETTERBOX_FILM,
                saturation = 0f, contrast = 1.56f, brightness = -0.06f,
                hasGrain = true, hasLetterbox = true, vignetteAlpha = 0.78f
            ),
            optionalGrade = ColorGrade(saturation = 0f, contrast = 1.38f, shadows = -22f, highlights = 12f)
        ),
        VisualEffectPreset(
            id = "crisp_4k",
            name = "Crisp 4K Pro",
            category = EffectPresetCategory.FILM,
            badge = "4K",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.82f, 0.82f, 0.68f, 0.15f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD,
                contrast = 1.26f, saturation = 1.28f, brightness = 0.05f, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(contrast = 1.18f, saturation = 58f, midDetail = 28f)
        ),
        VisualEffectPreset(
            id = "halation_35mm",
            name = "35mm Halation",
            category = EffectPresetCategory.FILM,
            badge = "HAL",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.HALATION, 0.68f, 0.68f, 0.52f, 0.7f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.34f, 0.34f, 0.55f, 0.35f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LETTERBOX_FILM,
                tintHex = 0xFFFF6E40L, tintAlpha = 0.18f, glowAlpha = 0.34f, glowColorHex = 0xFFFF5252L,
                contrast = 1.18f, saturation = 1.15f, hasGrain = true, hasLetterbox = true
            )
        ),
        VisualEffectPreset(
            id = "volumetric_godrays",
            name = "God Rays",
            category = EffectPresetCategory.GLOW,
            badge = "RAY",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.LIGHT_RAYS, 0.72f, 0.72f, 0.58f, 0.45f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LIGHT_LEAK,
                glowAlpha = 0.42f, glowColorHex = 0xFFFFE082L, brightness = 0.08f, contrast = 1.12f
            )
        ),
        VisualEffectPreset(
            id = "anamorphic_flare",
            name = "Cinema Flare",
            category = EffectPresetCategory.GLOW,
            badge = "FLR",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.LENS_FLARE, 0.74f, 0.74f, 0.5f, 0.35f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.LIGHT_LEAK,
                tintHex = 0xFF40C4FFL, tintAlpha = 0.16f, glowAlpha = 0.38f, glowColorHex = 0xFF80D8FFL
            )
        ),
        VisualEffectPreset(
            id = "velocity_blur",
            name = "Motion Blur",
            category = EffectPresetCategory.BLUR,
            badge = "VEL",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.MOTION_BLUR, 0.62f, 0.62f, 0.5f, 0.25f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.RADIAL_ZOOM, hasBlurHint = true, contrast = 1.08f
            )
        ),
        VisualEffectPreset(
            id = "echo_trails",
            name = "Echo Trail",
            category = EffectPresetCategory.DREAM,
            badge = "ECH",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.ECHO_TRAIL, 0.65f, 0.65f, 0.55f, 0.6f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.DUOTONE_NEON,
                tintHex = 0xFF7C4DFFL, tintAlpha = 0.2f, glowAlpha = 0.26f, glowColorHex = 0xFFEA80FCL
            )
        ),
        VisualEffectPreset(
            id = "handheld_shake",
            name = "Impact Shake",
            category = EffectPresetCategory.GLITCH,
            badge = "SHK",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CAMERA_SHAKE, 0.58f, 0.58f, 0.64f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.RGB_SPLIT, hasRgbSplit = true, contrast = 1.18f
            )
        ),
        VisualEffectPreset(
            id = "liquid_displacement",
            name = "Heat Ripple",
            category = EffectPresetCategory.DREAM,
            badge = "DSP",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.DISPLACEMENT, 0.62f, 0.62f, 0.55f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.SOFT_BLUR, hasBlurHint = true, tintHex = 0xFFFFAB40L, tintAlpha = 0.14f
            )
        ),
        VisualEffectPreset(
            id = "studio_light_wrap",
            name = "Edge Light Wrap",
            category = EffectPresetCategory.GLOW,
            badge = "WRP",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.LIGHT_WRAP, 0.6f, 0.6f, 0.48f, 0.5f),
                EffectPresetEffectSpec(EffectType.EDGE_COLOR_MATCH, 0.48f, 0.48f, 0.5f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                mode = PreviewRenderMode.STANDARD, glowAlpha = 0.28f, glowColorHex = 0xFFFFF59DL, contrast = 1.1f
            )
        )
    )

    fun byCategory(category: EffectPresetCategory): List<VisualEffectPreset> {
        return if (category == EffectPresetCategory.ALL) allPresets
        else allPresets.filter { it.category == category }
    }
}
