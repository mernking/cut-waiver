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

data class EffectPresetPreviewStyle(
    val tintHex: Long = 0x00000000L,
    val tintAlpha: Float = 0f,
    val saturation: Float = 1f,
    val contrast: Float = 1f,
    val brightness: Float = 0f,
    val glowAlpha: Float = 0f,
    val glowColorHex: Long = 0xFFFFE0B2L,
    val vignetteAlpha: Float = 0f,
    val hasScanlines: Boolean = false,
    val hasRgbSplit: Boolean = false,
    val hasGrain: Boolean = false,
    val hasPixelate: Boolean = false,
    val hasBlurHint: Boolean = false,
    val hasEdgeLines: Boolean = false,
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

object EffectPresetsCatalog {

    val allPresets: List<VisualEffectPreset> = listOf(
        // --- RETRO ---
        VisualEffectPreset(
            id = "vhs_tape",
            name = "VHS Tape",
            category = EffectPresetCategory.RETRO,
            badge = "90s",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLITCH_VHS, 0.58f, 0.58f, 0.42f, 0.55f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.46f, 0.46f, 0.62f, 0.35f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.35f, 0.35f, 0.55f, 0.65f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF8C6239L, tintAlpha = 0.22f, saturation = 0.85f, contrast = 1.06f,
                hasScanlines = true, hasRgbSplit = true, hasGrain = true, vignetteAlpha = 0.45f
            )
        ),
        VisualEffectPreset(
            id = "dv_cam_98",
            name = "DV Cam '98",
            category = EffectPresetCategory.RETRO,
            badge = "DV",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.34f, 0.34f, 0.55f, 0.45f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.38f, 0.38f, 0.45f, 0.5f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.32f, 0.32f, 0.4f, 0.3f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF4A789CL, tintAlpha = 0.16f, saturation = 0.92f, contrast = 1.12f,
                hasScanlines = true, hasGrain = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "super_8_gold",
            name = "Super 8 Gold",
            category = EffectPresetCategory.RETRO,
            badge = "8mm",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.32f, 0.32f, 0.55f, 0.7f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.58f, 0.58f, 0.7f, 0.25f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.55f, 0.55f, 0.45f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFFD99A4EL, tintAlpha = 0.28f, saturation = 1.1f, contrast = 1.08f,
                glowAlpha = 0.28f, glowColorHex = 0xFFFFD180L, hasGrain = true, vignetteAlpha = 0.62f
            )
        ),
        // --- GLITCH ---
        VisualEffectPreset(
            id = "rgb_split",
            name = "RGB Split",
            category = EffectPresetCategory.GLITCH,
            badge = "RGB",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.78f, 0.78f, 0.72f, 0.55f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.36f, 0.36f, 0.5f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                contrast = 1.18f, saturation = 1.25f, hasRgbSplit = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "data_glitch",
            name = "Data Glitch",
            category = EffectPresetCategory.GLITCH,
            badge = "VHS",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLITCH_VHS, 0.85f, 0.85f, 0.78f, 0.65f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.62f, 0.62f, 0.65f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF00E5FFL, tintAlpha = 0.14f, contrast = 1.2f,
                hasScanlines = true, hasRgbSplit = true
            )
        ),
        VisualEffectPreset(
            id = "pixel_mosaic",
            name = "Arcade Pixel",
            category = EffectPresetCategory.GLITCH,
            badge = "8-Bit",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.PIXELATE, 0.44f, 0.44f, 0.5f, 0.5f),
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.35f, 0.35f, 0.5f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                saturation = 1.3f, contrast = 1.2f, hasPixelate = true, useAltPreviewImage = true
            )
        ),
        // --- GLOW ---
        VisualEffectPreset(
            id = "highlight_bloom",
            name = "Soft Bloom",
            category = EffectPresetCategory.GLOW,
            badge = "Pro",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.55f, 0.55f, 0.6f, 0.7f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.22f, 0.22f, 0.6f, 0.7f)
            ),
            preview = EffectPresetPreviewStyle(
                brightness = 0.08f, glowAlpha = 0.5f, glowColorHex = 0xFFFFF3E0L, vignetteAlpha = 0.25f
            )
        ),
        VisualEffectPreset(
            id = "film_halation",
            name = "Film Halation",
            category = EffectPresetCategory.GLOW,
            badge = "Cine",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.62f, 0.62f, 0.45f, 0.85f),
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.28f, 0.28f, 0.5f, 0.35f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFFE65100L, tintAlpha = 0.16f, glowAlpha = 0.46f,
                glowColorHex = 0xFFFF7043L, hasGrain = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "golden_aura",
            name = "Golden Aura",
            category = EffectPresetCategory.GLOW,
            badge = "Warm",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.68f, 0.68f, 0.75f, 0.65f),
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.26f, 0.26f, 0.6f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFFFFB74DL, tintAlpha = 0.22f, saturation = 1.18f,
                glowAlpha = 0.52f, glowColorHex = 0xFFFFCC80L
            )
        ),
        // --- BLUR ---
        VisualEffectPreset(
            id = "cinema_dof",
            name = "Cinema DOF",
            category = EffectPresetCategory.BLUR,
            badge = "f/1.4",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.64f, 0.64f, 0.5f, 0.6f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.32f, 0.32f, 0.55f, 0.65f)
            ),
            preview = EffectPresetPreviewStyle(
                contrast = 1.06f, hasBlurHint = true, vignetteAlpha = 0.4f
            )
        ),
        VisualEffectPreset(
            id = "radial_speed",
            name = "Radial Speed",
            category = EffectPresetCategory.BLUR,
            badge = "Fast",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.RADIAL_BLUR, 0.62f, 0.62f, 0.5f, 0.5f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.28f, 0.28f, 0.45f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                contrast = 1.1f, hasBlurHint = true, hasRgbSplit = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "drift_motion",
            name = "Drift Blur",
            category = EffectPresetCategory.BLUR,
            badge = "Flow",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.DRIFT_BLUR, 0.55f, 0.55f, 0.6f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                brightness = 0.04f, hasBlurHint = true, glowAlpha = 0.22f
            )
        ),
        // --- NEON ---
        VisualEffectPreset(
            id = "cyber_neon",
            name = "Cyberpunk Neon",
            category = EffectPresetCategory.NEON,
            badge = "Neon",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.72f, 0.72f, 0.58f, 0.82f),
                EffectPresetEffectSpec(EffectType.CHROMATIC, 0.48f, 0.48f, 0.62f, 0.55f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.45f, 0.45f, 0.42f, 0.6f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFFD500F9L, tintAlpha = 0.24f, saturation = 1.38f, contrast = 1.24f,
                glowAlpha = 0.52f, glowColorHex = 0xFF00E5FFL, hasRgbSplit = true, vignetteAlpha = 0.5f
            ),
            optionalGrade = ColorGrade(
                saturation = 66f, contrast = 1.18f, temp = -16f, tint = 18f
            )
        ),
        VisualEffectPreset(
            id = "nightclub_flash",
            name = "Club Pulse",
            category = EffectPresetCategory.NEON,
            badge = "Beat",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.8f, 0.8f, 0.4f, 0.75f),
                EffectPresetEffectSpec(EffectType.RADIAL_BLUR, 0.34f, 0.34f, 0.5f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF2979FFL, tintAlpha = 0.24f, saturation = 1.3f,
                glowAlpha = 0.55f, glowColorHex = 0xFFFF4081L, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "electric_mirror",
            name = "Mirror Split",
            category = EffectPresetCategory.NEON,
            badge = "FX",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.MIRROR_FLIP, 0.75f, 0.75f, 0.5f, 0.5f),
                EffectPresetEffectSpec(EffectType.GLOW, 0.45f, 0.45f, 0.5f, 0.7f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF00BFA5L, tintAlpha = 0.18f, contrast = 1.14f,
                glowAlpha = 0.3f, glowColorHex = 0xFF18FFFFL
            )
        ),
        // --- COMIC ---
        VisualEffectPreset(
            id = "comic_pop",
            name = "Comic Pop",
            category = EffectPresetCategory.COMIC,
            badge = "Art",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.62f, 0.62f, 0.5f, 0.5f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.65f, 0.65f, 0.55f, 0.45f)
            ),
            preview = EffectPresetPreviewStyle(
                saturation = 1.45f, contrast = 1.38f, hasEdgeLines = true, useAltPreviewImage = true
            )
        ),
        VisualEffectPreset(
            id = "manga_bw",
            name = "Manga B&W",
            category = EffectPresetCategory.COMIC,
            badge = "Ink",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.POSTERIZE, 0.72f, 0.72f, 0.42f, 0.6f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.75f, 0.75f, 0.6f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                saturation = 0f, contrast = 1.48f, hasEdgeLines = true
            ),
            optionalGrade = ColorGrade(saturation = 0f, contrast = 1.28f)
        ),
        // --- DREAM ---
        VisualEffectPreset(
            id = "ethereal_haze",
            name = "Dreamy Haze",
            category = EffectPresetCategory.DREAM,
            badge = "Soft",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.66f, 0.66f, 0.8f, 0.65f),
                EffectPresetEffectSpec(EffectType.DRIFT_BLUR, 0.28f, 0.28f, 0.5f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFFCE93D8L, tintAlpha = 0.22f, brightness = 0.1f, saturation = 0.88f,
                glowAlpha = 0.56f, glowColorHex = 0xFFF3E5F5L, hasBlurHint = true
            )
        ),
        VisualEffectPreset(
            id = "pastel_veil",
            name = "Pastel Veil",
            category = EffectPresetCategory.DREAM,
            badge = "Air",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.GLOW, 0.48f, 0.48f, 0.72f, 0.6f),
                EffectPresetEffectSpec(EffectType.CINEMA_DOF, 0.22f, 0.22f, 0.5f, 0.5f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF80DEEAL, tintAlpha = 0.22f, brightness = 0.1f, saturation = 0.92f,
                glowAlpha = 0.42f, glowColorHex = 0xFFE0F7FAL, useAltPreviewImage = true
            )
        ),
        // --- FILM ---
        VisualEffectPreset(
            id = "film_35mm",
            name = "35mm Cinema",
            category = EffectPresetCategory.FILM,
            badge = "35mm",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.36f, 0.36f, 0.55f, 0.42f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.38f, 0.38f, 0.5f, 0.6f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.26f, 0.26f, 0.4f, 0.35f)
            ),
            preview = EffectPresetPreviewStyle(
                contrast = 1.14f, saturation = 0.94f, hasGrain = true, vignetteAlpha = 0.48f
            )
        ),
        VisualEffectPreset(
            id = "teal_orange",
            name = "Teal & Orange",
            category = EffectPresetCategory.FILM,
            badge = "LUT",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.42f, 0.42f, 0.45f, 0.62f),
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.34f, 0.34f, 0.48f, 0.35f),
                EffectPresetEffectSpec(EffectType.GLOW, 0.22f, 0.22f, 0.48f, 0.68f)
            ),
            preview = EffectPresetPreviewStyle(
                tintHex = 0xFF00838FL, tintAlpha = 0.2f, contrast = 1.18f, saturation = 1.15f,
                glowAlpha = 0.25f, glowColorHex = 0xFFFF8A65L, vignetteAlpha = 0.5f, useAltPreviewImage = true
            ),
            optionalGrade = ColorGrade(
                contrast = 1.16f, saturation = 58f, temp = 10f,
                lift = WheelGrade(hueX = -0.14f, hueY = 0.14f, luma = -0.02f),
                gain = WheelGrade(hueX = 0.18f, hueY = -0.10f, luma = 0.04f)
            )
        ),
        VisualEffectPreset(
            id = "noir_film",
            name = "Noir Contrast",
            category = EffectPresetCategory.FILM,
            badge = "B&W",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.FILM_GRAIN, 0.44f, 0.44f, 0.6f, 0.3f),
                EffectPresetEffectSpec(EffectType.VIGNETTE, 0.62f, 0.62f, 0.38f, 0.55f)
            ),
            preview = EffectPresetPreviewStyle(
                saturation = 0f, contrast = 1.32f, hasGrain = true, vignetteAlpha = 0.68f
            ),
            optionalGrade = ColorGrade(saturation = 0f, contrast = 1.25f, shadows = -14f)
        ),
        VisualEffectPreset(
            id = "crisp_4k",
            name = "Crisp 4K Boost",
            category = EffectPresetCategory.FILM,
            badge = "HD",
            effects = listOf(
                EffectPresetEffectSpec(EffectType.SHARPEN, 0.58f, 0.58f, 0.6f, 0.4f)
            ),
            preview = EffectPresetPreviewStyle(
                contrast = 1.12f, saturation = 1.12f, brightness = 0.04f, useAltPreviewImage = true
            )
        )
    )

    fun byCategory(category: EffectPresetCategory): List<VisualEffectPreset> {
        return if (category == EffectPresetCategory.ALL) allPresets
        else allPresets.filter { it.category == category }
    }
}
