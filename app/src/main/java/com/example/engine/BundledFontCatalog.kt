package com.example.engine

import androidx.annotation.FontRes
import com.example.R
import com.example.model.CustomFontEntry

enum class BundledFontCategory(val label: String) {
    ALL("All"),
    DISPLAY("Display"),
    SANS("Sans"),
    SERIF("Serif"),
    SCRIPT("Script"),
    MONO("Mono"),
    CUSTOM("Custom")
}

data class BundledFontSpec(
    val name: String,
    val resKey: String,
    @FontRes val resId: Int,
    val category: BundledFontCategory,
    val isBoldDefault: Boolean = false
) {
    val uriPath: String get() = "${BundledFontCatalog.RES_PREFIX}$resKey"

    fun toCustomFontEntry(): CustomFontEntry = CustomFontEntry(
        name = name,
        filePath = uriPath
    )
}

/**
 * Curated catalog of 43 free commercial-use (OFL / Apache 2.0) Google Fonts bundled locally
 * in app/src/main/res/font/ for offline zero-latency caption & text overlay rendering.
 */
object BundledFontCatalog {

    const val RES_PREFIX = "res://font/"

    val fonts: List<BundledFontSpec> = listOf(
        // Viral Display & Impact Fonts
        BundledFontSpec("Bebas Neue", "bebas_neue", R.font.bebas_neue, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Anton", "anton", R.font.anton, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Bangers", "bangers", R.font.bangers, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Montserrat", "montserrat", R.font.montserrat, BundledFontCategory.SANS, true),
        BundledFontSpec("Oswald", "oswald", R.font.oswald, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Poppins", "poppins", R.font.poppins, BundledFontCategory.SANS),
        BundledFontSpec("Inter", "inter", R.font.inter, BundledFontCategory.SANS),
        BundledFontSpec("Playfair Display", "playfair_display", R.font.playfair_display, BundledFontCategory.SERIF),
        BundledFontSpec("Pacifico", "pacifico", R.font.pacifico, BundledFontCategory.SCRIPT),
        BundledFontSpec("Permanent Marker", "permanent_marker", R.font.permanent_marker, BundledFontCategory.SCRIPT),
        BundledFontSpec("JetBrains Mono", "jetbrains_mono", R.font.jetbrains_mono, BundledFontCategory.MONO),
        BundledFontSpec("Black Ops One", "black_ops_one", R.font.black_ops_one, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Righteous", "righteous", R.font.righteous, BundledFontCategory.DISPLAY),
        BundledFontSpec("Passion One", "passion_one", R.font.passion_one, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Luckiest Guy", "luckiest_guy", R.font.luckiest_guy, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Lilita One", "lilita_one", R.font.lilita_one, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Bungee", "bungee", R.font.bungee, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Archivo Black", "archivo_black", R.font.archivo_black, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Titan One", "titan_one", R.font.titan_one, BundledFontCategory.DISPLAY, true),
        BundledFontSpec("Teko", "teko", R.font.teko, BundledFontCategory.DISPLAY),
        BundledFontSpec("Staatliches", "staatliches", R.font.staatliches, BundledFontCategory.DISPLAY),
        BundledFontSpec("Rubik Mono One", "rubik_mono_one", R.font.rubik_mono_one, BundledFontCategory.DISPLAY, true),

        // Clean Modern Sans
        BundledFontSpec("Roboto", "roboto", R.font.roboto, BundledFontCategory.SANS),
        BundledFontSpec("Rubik", "rubik", R.font.rubik, BundledFontCategory.SANS),
        BundledFontSpec("DM Sans", "dm_sans", R.font.dm_sans, BundledFontCategory.SANS),
        BundledFontSpec("Space Grotesk", "space_grotesk", R.font.space_grotesk, BundledFontCategory.SANS),
        BundledFontSpec("Outfit", "outfit", R.font.outfit, BundledFontCategory.SANS),
        BundledFontSpec("Plus Jakarta Sans", "plus_jakarta_sans", R.font.plus_jakarta_sans, BundledFontCategory.SANS),
        BundledFontSpec("Raleway", "raleway", R.font.raleway, BundledFontCategory.SANS),
        BundledFontSpec("Work Sans", "work_sans", R.font.work_sans, BundledFontCategory.SANS),

        // Editorial & Classic Serif
        BundledFontSpec("Merriweather", "merriweather", R.font.merriweather, BundledFontCategory.SERIF),
        BundledFontSpec("Cinzel", "cinzel", R.font.cinzel, BundledFontCategory.SERIF),
        BundledFontSpec("Lora", "lora", R.font.lora, BundledFontCategory.SERIF),
        BundledFontSpec("Abril Fatface", "abril_fatface", R.font.abril_fatface, BundledFontCategory.SERIF),
        BundledFontSpec("DM Serif Display", "dm_serif_display", R.font.dm_serif_display, BundledFontCategory.SERIF),

        // Script, Brush & Handwritten
        BundledFontSpec("Caveat", "caveat", R.font.caveat, BundledFontCategory.SCRIPT),
        BundledFontSpec("Dancing Script", "dancing_script", R.font.dancing_script, BundledFontCategory.SCRIPT),
        BundledFontSpec("Lobster", "lobster", R.font.lobster, BundledFontCategory.SCRIPT),
        BundledFontSpec("Satisfy", "satisfy", R.font.satisfy, BundledFontCategory.SCRIPT),
        BundledFontSpec("Shadows Into Light", "shadows_into_light", R.font.shadows_into_light, BundledFontCategory.SCRIPT),

        // Monospace & Retro Pixel
        BundledFontSpec("Space Mono", "space_mono", R.font.space_mono, BundledFontCategory.MONO),
        BundledFontSpec("Roboto Mono", "roboto_mono", R.font.roboto_mono, BundledFontCategory.MONO),
        BundledFontSpec("Press Start 2P", "press_start_2p", R.font.press_start_2p, BundledFontCategory.MONO)
    )

    private val byUriPath: Map<String, BundledFontSpec> = fonts.associateBy { it.uriPath }
    private val byResKey: Map<String, BundledFontSpec> = fonts.associateBy { it.resKey }
    private val byNameLower: Map<String, BundledFontSpec> = fonts.associateBy { it.name.lowercase() }

    val customFontEntries: List<CustomFontEntry> = fonts.map { it.toCustomFontEntry() }

    fun findByPath(filePath: String?): BundledFontSpec? {
        if (filePath.isNullOrBlank()) return null
        return byUriPath[filePath] ?: run {
            if (filePath.startsWith(RES_PREFIX)) {
                byResKey[filePath.removePrefix(RES_PREFIX)]
            } else {
                null
            }
        }
    }

    fun findByName(name: String?): BundledFontSpec? {
        if (name.isNullOrBlank()) return null
        return byNameLower[name.trim().lowercase()]
    }

    fun categoryFor(entry: CustomFontEntry): BundledFontCategory {
        val spec = findByPath(entry.filePath) ?: findByName(entry.name)
        if (spec != null) return spec.category
        return when (entry.name) {
            "System Serif" -> BundledFontCategory.SERIF
            "System Mono" -> BundledFontCategory.MONO
            "System Bold", "System Sans" -> BundledFontCategory.SANS
            else -> BundledFontCategory.CUSTOM
        }
    }
}
