package com.example.engine

import android.graphics.Bitmap
import kotlin.math.roundToInt

data class ScopeData(
    val waveformCols: Int = 64,
    val waveformRows: Int = 32,
    val lumaWaveform: FloatArray = FloatArray(64 * 32),
    val paradeCols: Int = 40,
    val paradeRows: Int = 32,
    val paradeR: FloatArray = FloatArray(40 * 32),
    val paradeG: FloatArray = FloatArray(40 * 32),
    val paradeB: FloatArray = FloatArray(40 * 32),
    val vectorSize: Int = 48,
    val vectorscopeGrid: FloatArray = FloatArray(48 * 48)
)

object ScopeAnalyzer {

    fun analyze(bitmap: Bitmap?): ScopeData {
        if (bitmap == null) return ScopeData()

        val w = 128
        val h = 72
        val scaled = if (bitmap.width == w && bitmap.height == h) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        }

        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== bitmap) scaled.recycle()

        val wfCols = 64
        val wfRows = 32
        val lumaWf = FloatArray(wfCols * wfRows)

        val pCols = 40
        val pRows = 32
        val pR = FloatArray(pCols * pRows)
        val pG = FloatArray(pCols * pRows)
        val pB = FloatArray(pCols * pRows)

        val vecSize = 48
        val vec = FloatArray(vecSize * vecSize)

        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = pixels[y * w + x]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF

                // Rec.709 Luma
                val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
                val wfX = (x * wfCols) / w
                val wfY = ((1f - luma) * (wfRows - 1)).roundToInt().coerceIn(0, wfRows - 1)
                lumaWf[wfY * wfCols + wfX] += 1f

                // RGB Parade columns
                val pX = (x * pCols) / w
                val rRow = ((1f - r / 255f) * (pRows - 1)).roundToInt().coerceIn(0, pRows - 1)
                val gRow = ((1f - g / 255f) * (pRows - 1)).roundToInt().coerceIn(0, pRows - 1)
                val bRow = ((1f - b / 255f) * (pRows - 1)).roundToInt().coerceIn(0, pRows - 1)
                pR[rRow * pCols + pX] += 1f
                pG[gRow * pCols + pX] += 1f
                pB[bRow * pCols + pX] += 1f

                // Vectorscope Cb / Cr (-0.5..0.5)
                val cb = (-0.168736f * r - 0.331264f * g + 0.5f * b) / 255f
                val cr = (0.5f * r - 0.418688f * g - 0.081312f * b) / 255f
                val vx = ((cb + 0.5f) * (vecSize - 1)).roundToInt().coerceIn(0, vecSize - 1)
                val vy = ((0.5f - cr) * (vecSize - 1)).roundToInt().coerceIn(0, vecSize - 1)
                vec[vy * vecSize + vx] += 1f
            }
        }

        normalizeInPlace(lumaWf, 6f)
        normalizeInPlace(pR, 5f)
        normalizeInPlace(pG, 5f)
        normalizeInPlace(pB, 5f)
        normalizeInPlace(vec, 12f)

        return ScopeData(
            waveformCols = wfCols,
            waveformRows = wfRows,
            lumaWaveform = lumaWf,
            paradeCols = pCols,
            paradeRows = pRows,
            paradeR = pR,
            paradeG = pG,
            paradeB = pB,
            vectorSize = vecSize,
            vectorscopeGrid = vec
        )
    }

    private fun normalizeInPlace(arr: FloatArray, ceiling: Float) {
        for (i in arr.indices) {
            arr[i] = (arr[i] / ceiling).coerceIn(0f, 1f)
        }
    }
}
