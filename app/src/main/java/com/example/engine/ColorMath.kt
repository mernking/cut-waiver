package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import com.example.model.ColorGrade
import kotlin.math.pow

object ColorMath {

    /**
     * Builds an Android ColorMatrix approximating the full 3-way wheels + Primaries grade
     * for ultra-fast hardware-accelerated Compose Canvas / Paint rendering.
     */
    fun buildColorMatrix(grade: ColorGrade): ColorMatrix {
        if (grade.isNeutral) return ColorMatrix()

        // Match ShaderLib.COLOR_GRADE_FRAGMENT scaling closely:
        // uTemp = temp/100f, uTint = tint/100f, gainV = 1 + uGain, lift*(1-c) + offset.
        val tempNorm = (grade.temp / 100f).coerceIn(-2f, 2f)
        val tintNorm = (grade.tint / 100f).coerceIn(-2f, 2f)

        val rGain = ((1f + grade.gain.r) - grade.lift.r + grade.gamma.r * 0.4f).coerceIn(0.05f, 3f)
        val gGain = ((1f + grade.gain.g) - grade.lift.g + grade.gamma.g * 0.4f).coerceIn(0.05f, 3f)
        val bGain = ((1f + grade.gain.b) - grade.lift.b + grade.gamma.b * 0.4f).coerceIn(0.05f, 3f)

        val shadowShift = (grade.shadows / 100f) * 0.35f * 0.5f
        val highlightShift = (grade.highlights / 100f) * 0.35f * 0.5f
        val lumaBias = (shadowShift + highlightShift) * 255f

        val rBias = (grade.lift.r + grade.offset.r + tempNorm * 0.14f - tintNorm * 0.06f) * 255f + lumaBias
        val gBias = (grade.lift.g + grade.offset.g + tintNorm * 0.12f) * 255f + lumaBias
        val bBias = (grade.lift.b + grade.offset.b - tempNorm * 0.14f - tintNorm * 0.06f) * 255f + lumaBias

        // Contrast around pivot
        val c = grade.contrast.coerceIn(0.1f, 2.5f)
        val pivotOffset = 255f * grade.pivot.coerceIn(0.05f, 0.95f) * (1f - c)

        val contrastAndGain = ColorMatrix(
            floatArrayOf(
                c * rGain, 0f, 0f, 0f, c * rBias + pivotOffset,
                0f, c * gGain, 0f, 0f, c * gBias + pivotOffset,
                0f, 0f, c * bGain, 0f, c * bBias + pivotOffset,
                0f, 0f, 0f, 1f, 0f
            )
        )

        // Saturation + Color Boost
        val satFactor = ((grade.saturation / 50f) + (grade.colorBoost / 100f) * 0.5f).coerceIn(0f, 2.5f)
        val satMatrix = ColorMatrix().apply { setSaturation(satFactor) }

        val result = ColorMatrix()
        result.setConcat(satMatrix, contrastAndGain)
        return result
    }

    /**
     * Applies full-precision Lift/Gamma/Gain/Offset/Pivot/Shadows/Highlights/Saturation
     * matching ShaderLib.COLOR_GRADE_FRAGMENT closely for paused previews and scopes.
     */
    fun applyPrecisionGrade(source: Bitmap, grade: ColorGrade): Bitmap {
        if (grade.isNeutral) return source

        val w = source.width
        val h = source.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val gainR = (1f + grade.gain.r).coerceAtLeast(0.05f)
        val gainG = (1f + grade.gain.g).coerceAtLeast(0.05f)
        val gainB = (1f + grade.gain.b).coerceAtLeast(0.05f)
        val liftR = grade.lift.r
        val liftG = grade.lift.g
        val liftB = grade.lift.b
        val offR = grade.offset.r
        val offG = grade.offset.g
        val offB = grade.offset.b
        val gExpR = (1f - grade.gamma.r * 0.65f).coerceIn(0.25f, 2.5f)
        val gExpG = (1f - grade.gamma.g * 0.65f).coerceIn(0.25f, 2.5f)
        val gExpB = (1f - grade.gamma.b * 0.65f).coerceIn(0.25f, 2.5f)

        val uTemp = grade.temp / 100f
        val uTint = grade.tint / 100f
        val tempR = uTemp * 0.14f - uTint * 0.06f
        val tempG = uTint * 0.12f
        val tempB = -uTemp * 0.14f - uTint * 0.06f

        val uContrast = grade.contrast.coerceIn(0.1f, 2.5f)
        val uPivot = grade.pivot.coerceIn(0.05f, 0.95f)
        val uShadows = grade.shadows / 100f
        val uHighlights = grade.highlights / 100f
        val uSat = grade.saturation / 50f
        val uColorBoost = grade.colorBoost / 100f

        for (idx in pixels.indices) {
            val p = pixels[idx]
            val a = p ushr 24
            var r = ((p ushr 16) and 0xFF) / 255f
            var g = ((p ushr 8) and 0xFF) / 255f
            var b = (p and 0xFF) / 255f

            // Lift / Gain / Offset / Gamma
            r = (r * gainR + liftR * (1f - r) + offR).coerceIn(0f, 1f).pow(gExpR)
            g = (g * gainG + liftG * (1f - g) + offG).coerceIn(0f, 1f).pow(gExpG)
            b = (b * gainB + liftB * (1f - b) + offB).coerceIn(0f, 1f).pow(gExpB)

            // Temp & Tint
            r += tempR
            g += tempG
            b += tempB

            // Contrast around pivot
            r = (r - uPivot) * uContrast + uPivot
            g = (g - uPivot) * uContrast + uPivot
            b = (b - uPivot) * uContrast + uPivot

            // Shadows & Highlights recovery
            var lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val shadW = (1f - lum * 2f).coerceIn(0f, 1f)
            val hiW = ((lum - 0.5f) * 2f).coerceIn(0f, 1f)
            val shDelta = (uShadows * shadW + uHighlights * hiW) * 0.35f
            r += shDelta
            g += shDelta
            b += shDelta

            // Saturation + Vibrance ColorBoost
            lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val maxC = maxOf(r, maxOf(g, b))
            val minC = minOf(r, minOf(g, b))
            val satAmt = (uSat + uColorBoost * (1f - kotlin.math.abs(maxC - minC))).coerceIn(0f, 2.5f)
            val cr = r.coerceIn(0f, 1f)
            val cg = g.coerceIn(0f, 1f)
            val cb = b.coerceIn(0f, 1f)
            r = (lum + (cr - lum) * satAmt).coerceIn(0f, 1f)
            g = (lum + (cg - lum) * satAmt).coerceIn(0f, 1f)
            b = (lum + (cb - lum) * satAmt).coerceIn(0f, 1f)

            val ri = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gi = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bi = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
            pixels[idx] = (a shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Converts ColorGrade into Media3 GPU Effects for Transformer hardware export.
     */
    @OptIn(UnstableApi::class)
    fun buildMedia3Effects(grade: ColorGrade): List<Effect> {
        if (grade.isNeutral) return emptyList()

        val effects = mutableListOf<Effect>()

        val tempNorm = (grade.temp / 100f).coerceIn(-2f, 2f)
        val tintNorm = (grade.tint / 100f).coerceIn(-2f, 2f)
        val rScale = (1f + grade.gain.r + grade.gamma.r * 0.4f + tempNorm * 0.28f - tintNorm * 0.12f)
            .coerceIn(0.2f, 2.5f)
        val gScale = (1f + grade.gain.g + grade.gamma.g * 0.4f + tintNorm * 0.24f)
            .coerceIn(0.2f, 2.5f)
        val bScale = (1f + grade.gain.b + grade.gamma.b * 0.4f - tempNorm * 0.28f - tintNorm * 0.12f)
            .coerceIn(0.2f, 2.5f)

        effects.add(
            RgbAdjustment.Builder()
                .setRedScale(rScale)
                .setGreenScale(gScale)
                .setBlueScale(bScale)
                .build()
        )

        val contrastDelta = (grade.contrast - 1f).coerceIn(-0.9f, 0.9f)
        if (kotlin.math.abs(contrastDelta) > 0.01f) {
            effects.add(Contrast(contrastDelta))
        }

        val satDelta = ((grade.saturation - 50f) * 2f + grade.colorBoost * 0.6f).coerceIn(-100f, 100f)
        val lightDelta = (grade.offset.y * 40f + grade.lift.y * 25f).coerceIn(-100f, 100f)
        if (kotlin.math.abs(satDelta) > 0.5f || kotlin.math.abs(lightDelta) > 0.5f) {
            effects.add(
                HslAdjustment.Builder()
                    .adjustSaturation(satDelta)
                    .adjustLightness(lightDelta)
                    .build()
            )
        }
        return effects
    }
}
