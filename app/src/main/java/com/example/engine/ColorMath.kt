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

        // Channel gain/offset contributions from Wheels + White Balance
        val tempNorm = grade.temp / 500f      // -1..1 (warm = +R, -B)
        val tintNorm = grade.tint / 100f      // -1..1 (magenta = +R+B, -G)

        val rGain = (1f + grade.gain.r * 0.65f + grade.gamma.r * 0.28f + tempNorm * 0.28f + tintNorm * 0.14f)
            .coerceIn(0.2f, 2.5f)
        val gGain = (1f + grade.gain.g * 0.65f + grade.gamma.g * 0.28f - tintNorm * 0.22f)
            .coerceIn(0.2f, 2.5f)
        val bGain = (1f + grade.gain.b * 0.65f + grade.gamma.b * 0.28f - tempNorm * 0.28f + tintNorm * 0.14f)
            .coerceIn(0.2f, 2.5f)

        val shadowShift = grade.shadows / 200f
        val highlightShift = grade.highlights / 220f

        val rBias = (grade.lift.r * 70f + grade.offset.r * 90f + shadowShift * 30f + highlightShift * 18f)
        val gBias = (grade.lift.g * 70f + grade.offset.g * 90f + shadowShift * 30f + highlightShift * 18f)
        val bBias = (grade.lift.b * 70f + grade.offset.b * 90f + shadowShift * 30f + highlightShift * 18f)

        // Contrast & Pivot
        val c = grade.contrast.coerceIn(0.1f, 2.5f)
        val pivotOffset = 255f * grade.pivot.coerceIn(0.05f, 0.95f) * (1f - c)

        val contrastAndGain = ColorMatrix(
            floatArrayOf(
                c * rGain, 0f, 0f, 0f, pivotOffset + rBias,
                0f, c * gGain, 0f, 0f, pivotOffset + gBias,
                0f, 0f, c * bGain, 0f, pivotOffset + bBias,
                0f, 0f, 0f, 1f, 0f
            )
        )

        // Saturation + Color Boost
        val satFactor = ((grade.saturation / 50f) + (grade.colorBoost / 120f)).coerceIn(0f, 2.4f)
        val satMatrix = ColorMatrix().apply { setSaturation(satFactor) }

        val result = ColorMatrix()
        result.setConcat(contrastAndGain, satMatrix)
        return result
    }

    /**
     * Applies full-precision Lift/Gamma/Gain/Offset/Pivot/Shadows/Highlights/Saturation
     * to a downscaled preview or export bitmap for accurate scopes and color grading preview.
     */
    fun applyPrecisionGrade(source: Bitmap, grade: ColorGrade): Bitmap {
        if (grade.isNeutral) return source

        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(grade))
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        // Apply subtle nonlinear Gamma / MidDetail / Shadows curve if non-trivial
        val hasGammaOrCurve = grade.gamma.y != 0f || grade.shadows != 0f || grade.highlights != 0f
        if (!hasGammaOrCurve) return out

        val w = out.width
        val h = out.height
        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)

        val gammaExp = (1f - grade.gamma.y * 0.45f).coerceIn(0.45f, 1.8f)
        val shadowLift = (grade.shadows / 250f).coerceIn(-0.4f, 0.4f)
        val highlightPush = (grade.highlights / 250f).coerceIn(-0.4f, 0.4f)

        val lut = IntArray(256)
        for (i in 0..255) {
            var v = i / 255f
            if (gammaExp != 1f) {
                v = v.pow(gammaExp)
            }
            // Shadow curve (affects darks smoothly)
            val shadowWeight = (1f - v) * (1f - v)
            val highlightWeight = v * v
            v = (v + shadowLift * shadowWeight + highlightPush * highlightWeight).coerceIn(0f, 1f)
            lut[i] = (v * 255f + 0.5f).toInt().coerceIn(0, 255)
        }

        for (idx in pixels.indices) {
            val p = pixels[idx]
            val a = p ushr 24
            val r = lut[(p ushr 16) and 0xFF]
            val g = lut[(p ushr 8) and 0xFF]
            val b = lut[p and 0xFF]
            pixels[idx] = (a shl 24) or (r shl 16) or (g shl 8) or b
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

        val tempNorm = grade.temp / 500f
        val tintNorm = grade.tint / 100f
        val rScale = (1f + grade.gain.r * 0.6f + grade.gamma.r * 0.25f + tempNorm * 0.28f + tintNorm * 0.14f)
            .coerceIn(0.2f, 2.5f)
        val gScale = (1f + grade.gain.g * 0.6f + grade.gamma.g * 0.25f - tintNorm * 0.22f)
            .coerceIn(0.2f, 2.5f)
        val bScale = (1f + grade.gain.b * 0.6f + grade.gamma.b * 0.25f - tempNorm * 0.28f + tintNorm * 0.14f)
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
