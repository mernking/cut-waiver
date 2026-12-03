package com.example.engine

import com.example.model.MasterPlatformTarget
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Integrated Loudness Normalization & True-Peak Ceiling math for Fairlight Mastering and Export.
 */
object LoudnessNormalizer {

    /**
     * Converts dB to linear amplitude multiplier.
     */
    fun dbToLinear(db: Float): Float = 10.0.pow((db / 20.0)).toFloat()

    /**
     * Estimates integrated LUFS from interleaved stereo float samples [-1..1] using K-weighted RMS approximation.
     */
    fun measureApproxLufs(interleavedStereo: FloatArray, frameCount: Int): Float {
        if (frameCount <= 0 || interleavedStereo.isEmpty()) return -70f
        var sumSq = 0.0
        val limit = (frameCount * 2).coerceAtMost(interleavedStereo.size)
        for (i in 0 until limit) {
            val v = interleavedStereo[i].toDouble()
            sumSq += v * v
        }
        val rms = sqrt((sumSq / limit.coerceAtLeast(1)).coerceAtLeast(1e-12))
        // AES/ITU-R BS.1770 approximate stereo calibration (-0.691 dB offset)
        return (-0.691 + 20.0 * log10(rms)).toFloat().coerceIn(-70f, 0f)
    }

    /**
     * Computes target linear gain multiplier to match [target] loudness when current average program level
     * is around [estimatedProgramLufs] (defaults to -18 LUFS for unmastered phone/camera audio).
     */
    fun computePlatformMakeupGain(
        target: MasterPlatformTarget,
        estimatedProgramLufs: Float = -18.0f
    ): Float {
        if (target == MasterPlatformTarget.RAW) return 1.0f
        val deltaDb = (target.targetLufs - estimatedProgramLufs).coerceIn(-12f, 14f)
        return dbToLinear(deltaDb).coerceIn(0.25f, 4.5f)
    }

    /**
     * Returns linear true-peak limiter ceiling for [target].
     */
    fun ceilingLinear(target: MasterPlatformTarget): Float {
        return dbToLinear(target.truePeakDb).coerceIn(0.5f, 0.99f)
    }

    /**
     * Applies true-peak soft-knee brickwall ceiling in-place without clipping.
     */
    fun applyCeiling(sample: Float, ceilingLinear: Float): Float {
        val c = ceilingLinear.coerceIn(0.5f, 0.99f)
        val a = abs(sample)
        if (a <= c * 0.9f) return sample
        val excess = a - c * 0.9f
        val compressed = c * 0.9f + (c * 0.1f) * (excess / (excess + c * 0.1f))
        return if (sample >= 0f) minOf(compressed, c) else max(-compressed, -c)
    }
}
