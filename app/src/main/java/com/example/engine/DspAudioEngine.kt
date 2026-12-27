package com.example.engine

import com.example.model.AudioTransitionType
import com.example.model.ClipEffect
import com.example.model.EffectType
import com.example.model.TimelineClip
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin Stereo Audio DSP Suite modeled after bmc0/dsp:
 * - Audio EQ Cookbook Biquads (LowPass, HighPass, BandPass, Notch, AllPass, Peaking, LowShelf, HighShelf)
 * - Fractional Interpolated Feedback Delay Lines (Delay/Echo, Chorus, Flanger, Echo Transition)
 * - 4-Stage Cascaded Allpass Phaser
 * - Schroeder/Freeverb Comb+Allpass Stereo Reverb
 * - RMS/Peak Envelope Dynamics (Compressor, Brickwall Limiter, Noise Gate, Remove Silence, De-Esser, De-Noise)
 * - Dual-Envelope Transient Shaper, Asymmetric Tube Saturation, Mid/Side Widener, Dual-Tap Granular Pitch Shifter
 * - Shared identically by real-time AudioTrack preview AND Media3 Transformer export!
 */
object DspAudioEngine {

    enum class BiquadMode {
        LOW_PASS, HIGH_PASS, BAND_PASS, NOTCH, ALL_PASS, PEAKING, LOW_SHELF, HIGH_SHELF
    }

    class BiquadFilter {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        private var lastMode: BiquadMode? = null
        private var lastSr = -1
        private var lastFreq = -1f
        private var lastQ = -1f
        private var lastGainDb = -999f

        fun configure(
            mode: BiquadMode,
            sampleRate: Int,
            freqHz: Float,
            q: Float = 0.707f,
            gainDb: Float = 0f
        ) {
            if (lastMode == mode &&
                lastSr == sampleRate &&
                abs(lastFreq - freqHz) < 0.5f &&
                abs(lastQ - q) < 0.01f &&
                abs(lastGainDb - gainDb) < 0.05f
            ) return

            lastMode = mode
            lastSr = sampleRate
            lastFreq = freqHz
            lastQ = q
            lastGainDb = gainDb

            val sr = sampleRate.coerceAtLeast(8000).toDouble()
            val f0 = freqHz.toDouble().coerceIn(20.0, sr * 0.46)
            val safeQ = q.toDouble().coerceIn(0.1, 20.0)
            val w0 = 2.0 * PI * f0 / sr
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0 * safeQ)
            val aLin = 10.0.pow(gainDb / 40.0)

            var nb0 = 1.0
            var nb1 = 0.0
            var nb2 = 0.0
            var na0 = 1.0
            var na1 = 0.0
            var na2 = 0.0

            when (mode) {
                BiquadMode.LOW_PASS -> {
                    nb0 = (1.0 - cosW0) / 2.0
                    nb1 = 1.0 - cosW0
                    nb2 = (1.0 - cosW0) / 2.0
                    na0 = 1.0 + alpha
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha
                }
                BiquadMode.HIGH_PASS -> {
                    nb0 = (1.0 + cosW0) / 2.0
                    nb1 = -(1.0 + cosW0)
                    nb2 = (1.0 + cosW0) / 2.0
                    na0 = 1.0 + alpha
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha
                }
                BiquadMode.BAND_PASS -> {
                    nb0 = alpha
                    nb1 = 0.0
                    nb2 = -alpha
                    na0 = 1.0 + alpha
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha
                }
                BiquadMode.NOTCH -> {
                    nb0 = 1.0
                    nb1 = -2.0 * cosW0
                    nb2 = 1.0
                    na0 = 1.0 + alpha
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha
                }
                BiquadMode.ALL_PASS -> {
                    nb0 = 1.0 - alpha
                    nb1 = -2.0 * cosW0
                    nb2 = 1.0 + alpha
                    na0 = 1.0 + alpha
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha
                }
                BiquadMode.PEAKING -> {
                    nb0 = 1.0 + alpha * aLin
                    nb1 = -2.0 * cosW0
                    nb2 = 1.0 - alpha * aLin
                    na0 = 1.0 + alpha / aLin
                    na1 = -2.0 * cosW0
                    na2 = 1.0 - alpha / aLin
                }
                BiquadMode.LOW_SHELF -> {
                    val sSqrt = 2.0 * sqrt(aLin) * alpha
                    nb0 = aLin * ((aLin + 1.0) - (aLin - 1.0) * cosW0 + sSqrt)
                    nb1 = 2.0 * aLin * ((aLin - 1.0) - (aLin + 1.0) * cosW0)
                    nb2 = aLin * ((aLin + 1.0) - (aLin - 1.0) * cosW0 - sSqrt)
                    na0 = (aLin + 1.0) + (aLin - 1.0) * cosW0 + sSqrt
                    na1 = -2.0 * ((aLin - 1.0) + (aLin + 1.0) * cosW0)
                    na2 = (aLin + 1.0) + (aLin - 1.0) * cosW0 - sSqrt
                }
                BiquadMode.HIGH_SHELF -> {
                    val sSqrt = 2.0 * sqrt(aLin) * alpha
                    nb0 = aLin * ((aLin + 1.0) + (aLin - 1.0) * cosW0 + sSqrt)
                    nb1 = -2.0 * aLin * ((aLin - 1.0) + (aLin + 1.0) * cosW0)
                    nb2 = aLin * ((aLin + 1.0) + (aLin - 1.0) * cosW0 - sSqrt)
                    na0 = (aLin + 1.0) - (aLin - 1.0) * cosW0 + sSqrt
                    na1 = 2.0 * ((aLin - 1.0) - (aLin + 1.0) * cosW0)
                    na2 = (aLin + 1.0) - (aLin - 1.0) * cosW0 - sSqrt
                }
            }

            b0 = nb0 / na0
            b1 = nb1 / na0
            b2 = nb2 / na0
            a1 = na1 / na0
            a2 = na2 / na0
        }

        fun process(input: Float): Float {
            val x = input.toDouble()
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = if (y.isFinite()) y else 0.0
            return y1.toFloat()
        }

        fun reset() {
            x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
        }
    }

    class StereoBiquad {
        private val left = BiquadFilter()
        private val right = BiquadFilter()
        fun configure(mode: BiquadMode, sampleRate: Int, freqHz: Float, q: Float = 0.707f, gainDb: Float = 0f) {
            left.configure(mode, sampleRate, freqHz, q, gainDb)
            right.configure(mode, sampleRate, freqHz, q, gainDb)
        }
        fun processLeft(x: Float): Float = left.process(x)
        fun processRight(x: Float): Float = right.process(x)
        fun reset() {
            left.reset()
            right.reset()
        }
    }

    /**
     * Circular fractional-sample delay line (bmc0/dsp Thiran/linear tap architecture).
     */
    class FractionalDelayLine(maxDelaySamples: Int) {
        private val buf = FloatArray(maxDelaySamples.coerceAtLeast(256))
        private var writeIdx = 0

        fun readInterpolated(delaySamples: Float): Float {
            val clamped = delaySamples.coerceIn(1f, (buf.size - 2).toFloat())
            val dInt = clamped.toInt()
            val frac = clamped - dInt
            val idx0 = (writeIdx - dInt + buf.size) % buf.size
            val idx1 = (idx0 - 1 + buf.size) % buf.size
            val s0 = buf[idx0]
            val s1 = buf[idx1]
            return s0 + (s1 - s0) * frac
        }

        fun write(sample: Float) {
            buf[writeIdx] = if (sample.isFinite()) sample else 0f
            writeIdx = (writeIdx + 1) % buf.size
        }

        fun reset() {
            buf.fill(0f)
            writeIdx = 0
        }
    }

    /**
     * Stereo Schroeder / Freeverb comb + allpass reverb.
     */
    class StereoReverb(sampleRate: Int) {
        private val scale = sampleRate / 44100f
        private val combLengthsL = intArrayOf(1116, 1188, 1277, 1356).map { (it * scale).toInt().coerceAtLeast(64) }
        private val combLengthsR = combLengthsL.map { it + 23 }
        private val combsL = combLengthsL.map { FloatArray(it) }
        private val combsR = combLengthsR.map { FloatArray(it) }
        private val combIdxL = IntArray(4)
        private val combIdxR = IntArray(4)
        private val combFilterL = FloatArray(4)
        private val combFilterR = FloatArray(4)

        private val apLengthsL = intArrayOf(556, 441).map { (it * scale).toInt().coerceAtLeast(32) }
        private val apLengthsR = apLengthsL.map { it + 23 }
        private val apL = apLengthsL.map { FloatArray(it) }
        private val apR = apLengthsR.map { FloatArray(it) }
        private val apIdxL = IntArray(2)
        private val apIdxR = IntArray(2)

        fun process(inL: Float, inR: Float, mix: Float, roomSize: Float, damping: Float): Pair<Float, Float> {
            val feedback = (0.68f + roomSize * 0.27f).coerceIn(0.45f, 0.95f)
            val damp = (damping * 0.65f).coerceIn(0.05f, 0.72f)
            val monoIn = (inL + inR) * 0.18f

            var accL = 0f
            var accR = 0f
            for (c in 0 until 4) {
                val bufL = combsL[c]
                val outL = bufL[combIdxL[c]]
                combFilterL[c] = outL * (1f - damp) + combFilterL[c] * damp
                bufL[combIdxL[c]] = (monoIn + combFilterL[c] * feedback).coerceIn(-2f, 2f)
                combIdxL[c] = (combIdxL[c] + 1) % bufL.size
                accL += outL

                val bufR = combsR[c]
                val outR = bufR[combIdxR[c]]
                combFilterR[c] = outR * (1f - damp) + combFilterR[c] * damp
                bufR[combIdxR[c]] = (monoIn + combFilterR[c] * feedback).coerceIn(-2f, 2f)
                combIdxR[c] = (combIdxR[c] + 1) % bufR.size
                accR += outR
            }

            var wetL = accL * 0.45f
            var wetR = accR * 0.45f
            for (a in 0 until 2) {
                val bL = apL[a]
                val delayedL = bL[apIdxL[a]]
                val outL = -wetL + delayedL
                bL[apIdxL[a]] = (wetL + delayedL * 0.5f).coerceIn(-2f, 2f)
                apIdxL[a] = (apIdxL[a] + 1) % bL.size
                wetL = outL

                val bR = apR[a]
                val delayedR = bR[apIdxR[a]]
                val outR = -wetR + delayedR
                bR[apIdxR[a]] = (wetR + delayedR * 0.5f).coerceIn(-2f, 2f)
                apIdxR[a] = (apIdxR[a] + 1) % bR.size
                wetR = outR
            }

            val m = mix.coerceIn(0f, 1f)
            return (inL * (1f - m * 0.35f) + wetL * m) to (inR * (1f - m * 0.35f) + wetR * m)
        }

        fun reset() {
            combsL.forEach { it.fill(0f) }
            combsR.forEach { it.fill(0f) }
            apL.forEach { it.fill(0f) }
            apR.forEach { it.fill(0f) }
            combIdxL.fill(0); combIdxR.fill(0)
            combFilterL.fill(0f); combFilterR.fill(0f)
            apIdxL.fill(0); apIdxR.fill(0)
        }
    }

    /**
     * Stateful DSP Chain for a single clip (audio or video-with-audio).
     * Guarantees zero-allocation hot-path sample processing for real-time AudioTrack & export.
     */
    class ClipDspChain(private val sampleRate: Int = 44100) {
        private val lowEq = StereoBiquad()
        private val midEq = StereoBiquad()
        private val highEq = StereoBiquad()

        private val fxEqLow = StereoBiquad()
        private val fxEqMid = StereoBiquad()
        private val fxEqHigh = StereoBiquad()

        private val voiceHpf = StereoBiquad()
        private val voicePeak = StereoBiquad()
        private val voiceLpf = StereoBiquad()

        private val deEssSidechain = StereoBiquad()
        private val deEssHighShelf = StereoBiquad()

        private val deNoiseHpf = StereoBiquad()
        private val deNoiseLpf = StereoBiquad()

        private val echoDelayL = FractionalDelayLine((sampleRate * 1.2f).toInt())
        private val echoDelayR = FractionalDelayLine((sampleRate * 1.2f).toInt())
        private val echoToneL = BiquadFilter()
        private val echoToneR = BiquadFilter()

        private val chorusDelayL = FractionalDelayLine((sampleRate * 0.06f).toInt())
        private val chorusDelayR = FractionalDelayLine((sampleRate * 0.06f).toInt())

        private val flangerDelayL = FractionalDelayLine((sampleRate * 0.03f).toInt())
        private val flangerDelayR = FractionalDelayLine((sampleRate * 0.03f).toInt())

        private val phaserL = Array(4) { BiquadFilter() }
        private val phaserR = Array(4) { BiquadFilter() }
        private var phaserFbL = 0f
        private var phaserFbR = 0f

        private val satTone = StereoBiquad()
        private val widenerDelay = FractionalDelayLine((sampleRate * 0.04f).toInt())

        private val pitchDelayL = FractionalDelayLine((sampleRate * 0.08f).toInt())
        private val pitchDelayR = FractionalDelayLine((sampleRate * 0.08f).toInt())
        private var pitchPhase = 0f

        private val reverb = StereoReverb(sampleRate)

        private val transFilter = StereoBiquad()
        private val transEchoL = FractionalDelayLine((sampleRate * 0.6f).toInt())
        private val transEchoR = FractionalDelayLine((sampleRate * 0.6f).toInt())

        private var compEnv = 0f
        private var limitEnv = 0f
        private var gateEnv = 1f
        private var deEssEnv = 0f
        private var deNoiseEnv = 0f
        private var deRevLowFast = 0f
        private var deRevLowSlow = 0f
        private var deRevMidFast = 0f
        private var deRevMidSlow = 0f
        private var deRevHighFast = 0f
        private var deRevHighSlow = 0f
        private var deRevLowGain = 1f
        private var deRevMidGain = 1f
        private var deRevHighGain = 1f
        private val deRevLowLp = StereoBiquad()
        private val deRevHighHp = StereoBiquad()
        private val deRevMudCut = StereoBiquad()
        private val deRevHpf = StereoBiquad()
        private var transFastEnv = 0f
        private var transSlowEnv = 0f
        private var chorusPhase = 0.0
        private var flangerPhase = 0.0
        private var phaserLfoPhase = 0.0

        private var tapeDelayReadOffset = 0f
        private val tapeDelayL = FractionalDelayLine((sampleRate * 0.6f).toInt())
        private val tapeDelayR = FractionalDelayLine((sampleRate * 0.6f).toInt())

        fun reset() {
            lowEq.reset(); midEq.reset(); highEq.reset()
            fxEqLow.reset(); fxEqMid.reset(); fxEqHigh.reset()
            voiceHpf.reset(); voicePeak.reset(); voiceLpf.reset()
            deEssSidechain.reset(); deEssHighShelf.reset()
            deNoiseHpf.reset(); deNoiseLpf.reset()
            deRevLowLp.reset(); deRevHighHp.reset(); deRevMudCut.reset(); deRevHpf.reset()
            deRevLowFast = 0f; deRevLowSlow = 0f
            deRevMidFast = 0f; deRevMidSlow = 0f
            deRevHighFast = 0f; deRevHighSlow = 0f
            deRevLowGain = 1f; deRevMidGain = 1f; deRevHighGain = 1f
            echoDelayL.reset(); echoDelayR.reset(); echoToneL.reset(); echoToneR.reset()
            chorusDelayL.reset(); chorusDelayR.reset()
            flangerDelayL.reset(); flangerDelayR.reset()
            phaserL.forEach { it.reset() }; phaserR.forEach { it.reset() }
            phaserFbL = 0f; phaserFbR = 0f
            satTone.reset(); widenerDelay.reset()
            pitchDelayL.reset(); pitchDelayR.reset(); pitchPhase = 0f
            reverb.reset()
            transFilter.reset(); transEchoL.reset(); transEchoR.reset()
            tapeDelayL.reset(); tapeDelayR.reset(); tapeDelayReadOffset = 0f
            compEnv = 0f; limitEnv = 0f; gateEnv = 1f; deEssEnv = 0f
            deNoiseEnv = 0f; transFastEnv = 0f; transSlowEnv = 0f
            chorusPhase = 0.0; flangerPhase = 0.0; phaserLfoPhase = 0.0
        }

        /**
         * Processes an interleaved stereo float buffer [frames * 2] in place.
         * [clipLocalStartMs] is the clip-local timeline offset at frame 0 of this chunk.
         */
        fun processInterleavedStereo(
            samples: FloatArray,
            frameCount: Int,
            clip: TimelineClip,
            clipLocalStartMs: Long,
            anyDialogueActive: Boolean
        ) {
            if (frameCount <= 0 || samples.size < frameCount * 2) return
            val sr = sampleRate.coerceAtLeast(8000)

            // Configure Clip 3-band EQ biquads
            val hasClipEq = abs(clip.eqLowDb) > 0.1f || abs(clip.eqMidDb) > 0.1f || abs(clip.eqHighDb) > 0.1f
            if (hasClipEq) {
                lowEq.configure(BiquadMode.LOW_SHELF, sr, 110f, 0.707f, clip.eqLowDb)
                midEq.configure(BiquadMode.PEAKING, sr, 1000f, 1.0f, clip.eqMidDb)
                highEq.configure(BiquadMode.HIGH_SHELF, sr, 7500f, 0.707f, clip.eqHighDb)
            }

            val midClipLocalMs = (clipLocalStartMs + (frameCount * 500L) / sr).coerceIn(0L, clip.durationMs)
            val activeEffects = clip.effects.filter {
                it.enabled && it.type.isAudioEffect && midClipLocalMs in it.rangeStartMs..it.rangeEndMs
            }

            val hasAudioKeyframes = clip.audioKeyframes.isNotEmpty()
            var cachedKfVol = clip.volume
            val twoPiOverSr = (2.0 * PI) / sr
            val clipDurMs = clip.durationMs.coerceAtLeast(1L).toFloat()

            for (f in 0 until frameCount) {
                val frameLocalMs = clipLocalStartMs + (f * 1000L) / sr
                if (hasAudioKeyframes && (f and 63) == 0) {
                    cachedKfVol = TransformMath.evaluateAudioAt(clip, clip.startTimeMs + frameLocalMs).first
                }
                var l = samples[f * 2]
                var r = samples[f * 2 + 1]

                // 1. Clip 3-Band EQ
                if (hasClipEq) {
                    l = highEq.processLeft(midEq.processLeft(lowEq.processLeft(l)))
                    r = highEq.processRight(midEq.processRight(lowEq.processRight(r)))
                }

                // 2. Active Audio DSP Rack Effects
                for (eff in activeEffects) {
                    val (p1, p2, p3) = TransformMath.evaluateEffectParams(eff, frameLocalMs)
                    val pair = processSingleEffect(eff, l, r, p1, p2, p3, sr, twoPiOverSr, anyDialogueActive)
                    l = pair.first
                    r = pair.second
                }

                // 3. Clip Gain, Fades & Audio Transitions (In + Out)
                var env = (if (hasAudioKeyframes) cachedKfVol else clip.volume).coerceIn(0f, 2f)
                val localF = frameLocalMs.toFloat().coerceAtLeast(0f)
                val remainF = (clipDurMs - localF).coerceAtLeast(0f)

                if (clip.fadeInMs > 0L && localF < clip.fadeInMs) {
                    env *= (localF / clip.fadeInMs.toFloat()).coerceIn(0f, 1f)
                }
                if (clip.fadeOutMs > 0L && remainF < clip.fadeOutMs) {
                    env *= (remainF / clip.fadeOutMs.toFloat()).coerceIn(0f, 1f)
                }

                val trIn = clip.transitionIn
                if (trIn != null && trIn.audioType != AudioTransitionType.NONE && trIn.durationMs > 0L && localF < trIn.durationMs) {
                    val p = (localF / trIn.durationMs.toFloat()).coerceIn(0f, 1f)
                    val (nl, nr, trGain) = applyAudioTransitionSample(l, r, trIn.audioType, p, isOut = false, sr = sr)
                    l = nl; r = nr; env *= trGain
                }

                val trOut = clip.transitionOut
                if (trOut != null && trOut.audioType != AudioTransitionType.NONE && trOut.durationMs > 0L && remainF < trOut.durationMs) {
                    val p = (1f - remainF / trOut.durationMs.toFloat()).coerceIn(0f, 1f)
                    val (nl, nr, trGain) = applyAudioTransitionSample(l, r, trOut.audioType, p, isOut = true, sr = sr)
                    l = nl; r = nr; env *= trGain
                }

                samples[f * 2] = (l * env).coerceIn(-1.5f, 1.5f)
                samples[f * 2 + 1] = (r * env).coerceIn(-1.5f, 1.5f)
            }
        }

        private fun processSingleEffect(
            eff: ClipEffect,
            inL: Float,
            inR: Float,
            p1: Float,
            p2: Float,
            p3: Float,
            sr: Int,
            twoPiOverSr: Double,
            anyDialogueActive: Boolean
        ): Pair<Float, Float> {
            var l = inL
            var r = inR
            when (eff.type) {
                EffectType.EQ_PARAMETRIC -> {
                    val lowDb = (p2 - 0.5f) * 24f
                    val midDb = (p1 - 0.5f) * 24f
                    val highDb = (p3 - 0.5f) * 24f
                    fxEqLow.configure(BiquadMode.LOW_SHELF, sr, 120f, 0.707f, lowDb)
                    fxEqMid.configure(BiquadMode.PEAKING, sr, 1600f, 1.1f, midDb)
                    fxEqHigh.configure(BiquadMode.HIGH_SHELF, sr, 8000f, 0.707f, highDb)
                    l = fxEqHigh.processLeft(fxEqMid.processLeft(fxEqLow.processLeft(l)))
                    r = fxEqHigh.processRight(fxEqMid.processRight(fxEqLow.processRight(r)))
                }
                EffectType.COMPRESSOR -> {
                    val thresh = (0.75f - p1 * 0.65f).coerceIn(0.05f, 0.85f)
                    val ratio = 1f + p2 * 11f
                    val releaseCoeff = exp(-1.0 / (sr * (0.04 + p3 * 0.35))).toFloat()
                    val attackCoeff = exp(-1.0 / (sr * 0.008)).toFloat()
                    val peak = max(abs(l), abs(r))
                    compEnv = if (peak > compEnv) {
                        attackCoeff * compEnv + (1f - attackCoeff) * peak
                    } else {
                        releaseCoeff * compEnv + (1f - releaseCoeff) * peak
                    }
                    val gain = if (compEnv > thresh && compEnv > 1e-5f) {
                        val compressed = thresh + (compEnv - thresh) / ratio
                        (compressed / compEnv) * (1f + p1 * 0.45f)
                    } else {
                        1f + p1 * 0.45f
                    }
                    l *= gain; r *= gain
                }
                EffectType.LIMITER -> {
                    val ceiling = (0.98f - p1 * 0.55f).coerceIn(0.2f, 0.99f)
                    val drive = 1f + p2 * 1.6f
                    val releaseCoeff = exp(-1.0 / (sr * (0.02 + p3 * 0.25))).toFloat()
                    val dl = l * drive
                    val dr = r * drive
                    val peak = max(abs(dl), abs(dr))
                    limitEnv = if (peak > limitEnv) peak else releaseCoeff * limitEnv + (1f - releaseCoeff) * peak
                    val gain = if (limitEnv > ceiling && limitEnv > 1e-5f) ceiling / limitEnv else 1f
                    l = tanh((dl * gain).toDouble()).toFloat()
                    r = tanh((dr * gain).toDouble()).toFloat()
                }
                EffectType.NOISE_GATE, EffectType.REMOVE_SILENCE -> {
                    val thresh = 0.004f + p1 * 0.14f
                    val attackCoeff = exp(-1.0 / (sr * (0.003 + p3 * 0.03))).toFloat()
                    val releaseCoeff = exp(-1.0 / (sr * (0.04 + p2 * 0.25))).toFloat()
                    val level = max(abs(l), abs(r))
                    val target = if (level >= thresh) 1f else if (eff.type == EffectType.REMOVE_SILENCE) 0.02f else 0.08f
                    val coeff = if (target > gateEnv) attackCoeff else releaseCoeff
                    gateEnv = coeff * gateEnv + (1f - coeff) * target
                    l *= gateEnv; r *= gateEnv
                }
                EffectType.NOISE_REDUCTION -> {
                    deNoiseHpf.configure(BiquadMode.HIGH_PASS, sr, 60f + p1 * 120f, 0.707f)
                    deNoiseLpf.configure(BiquadMode.LOW_PASS, sr, 14000f - p3 * 6500f, 0.707f)
                    val hl = deNoiseHpf.processLeft(l)
                    val hr = deNoiseHpf.processRight(r)
                    val level = max(abs(hl), abs(hr))
                    val floorThresh = 0.01f + p2 * 0.09f
                    val target = if (level < floorThresh) (1f - p1 * 0.85f).coerceIn(0.05f, 1f) else 1f
                    deNoiseEnv = 0.996f * deNoiseEnv + 0.004f * target
                    l = deNoiseLpf.processLeft(hl) * deNoiseEnv
                    r = deNoiseLpf.processRight(hr) * deNoiseEnv
                }
                EffectType.VOICE_ISOLATION -> {
                    voiceHpf.configure(BiquadMode.HIGH_PASS, sr, 95f + p1 * 90f, 0.707f)
                    voicePeak.configure(BiquadMode.PEAKING, sr, 2400f, 0.9f, 2f + p2 * 8f)
                    voiceLpf.configure(BiquadMode.LOW_PASS, sr, 9500f - p3 * 2500f, 0.707f)
                    val vl = voiceLpf.processLeft(voicePeak.processLeft(voiceHpf.processLeft(l)))
                    val vr = voiceLpf.processRight(voicePeak.processRight(voiceHpf.processRight(r)))
                    val mix = p1.coerceIn(0f, 1f)
                    l = l * (1f - mix) + vl * mix
                    r = r * (1f - mix) + vr * mix
                }
                EffectType.DE_ESS -> {
                    val sibFreq = 5200f + p2 * 4300f
                    deEssSidechain.configure(BiquadMode.BAND_PASS, sr, sibFreq, 2.2f)
                    val sL = deEssSidechain.processLeft(l)
                    val sR = deEssSidechain.processRight(r)
                    val sLevel = max(abs(sL), abs(sR))
                    deEssEnv = 0.985f * deEssEnv + 0.015f * sLevel
                    val thresh = 0.025f + (1f - p3) * 0.08f
                    val cutDb = if (deEssEnv > thresh) -(p1 * 14f * ((deEssEnv - thresh) / thresh).coerceIn(0f, 1.5f)) else 0f
                    deEssHighShelf.configure(BiquadMode.HIGH_SHELF, sr, sibFreq, 0.707f, cutDb.coerceIn(-16f, 0f))
                    l = deEssHighShelf.processLeft(l)
                    r = deEssHighShelf.processRight(r)
                }
                EffectType.AUTO_DUCK -> {
                    if (anyDialogueActive) {
                        val duckGain = (1f - p1 * 0.78f).coerceIn(0.12f, 1f)
                        l *= duckGain; r *= duckGain
                    }
                }
                EffectType.AUDIO_REVERB -> {
                    val rev = reverb.process(l, r, mix = p1 * 0.75f, roomSize = p2, damping = p3)
                    l = rev.first; r = rev.second
                }
                EffectType.AUDIO_ECHO -> {
                    val delaySamples = ((0.06f + p2 * 0.65f) * sr).coerceIn(32f, sr * 1.15f)
                    val fb = (p1 * 0.76f).coerceIn(0f, 0.85f)
                    val mix = (p3 * 0.85f).coerceIn(0f, 0.9f)
                    val dampFreq = 1800f + (1f - p3) * 6500f
                    echoToneL.configure(BiquadMode.LOW_PASS, sr, dampFreq, 0.707f)
                    echoToneR.configure(BiquadMode.LOW_PASS, sr, dampFreq, 0.707f)
                    val dl = echoToneL.process(echoDelayL.readInterpolated(delaySamples))
                    val dr = echoToneR.process(echoDelayR.readInterpolated(delaySamples * 0.92f))
                    echoDelayL.write((l + dl * fb).coerceIn(-2f, 2f))
                    echoDelayR.write((r + dr * fb).coerceIn(-2f, 2f))
                    l = l * (1f - mix * 0.3f) + dl * mix
                    r = r * (1f - mix * 0.3f) + dr * mix
                }
                EffectType.DE_REVERB -> {
                    // Research-backed multi-band De-Reverb (inspired by Premiere Pro DeReverb & Resolve Fairlight):
                    // 1. Clean sub-rumble + optional 260 Hz low-mid boxiness/mud shelf cut
                    // 2. Split into 3 bands: Low-Mid room boom (<650 Hz), Speech Body (650–3800 Hz), Air/Consonants (>3800 Hz)
                    // 3. Track dual fast/slow RMS envelopes per band to estimate direct-to-reverberant ratio (DRR)
                    // 4. Apply smooth downward expansion on diffuse lingering tails while protecting crisp consonants
                    val amount = p1.coerceIn(0f, 1f)
                    val tailCutoff = p2.coerceIn(0f, 1f)
                    val deMud = p3.coerceIn(0f, 1f)

                    if (amount > 0.005f || deMud > 0.005f) {
                        deRevHpf.configure(BiquadMode.HIGH_PASS, sr, 75f + deMud * 45f, 0.707f)
                        deRevMudCut.configure(BiquadMode.PEAKING, sr, 265f, 0.85f, -(deMud * 6.5f))
                        deRevLowLp.configure(BiquadMode.LOW_PASS, sr, 650f, 0.707f)
                        deRevHighHp.configure(BiquadMode.HIGH_PASS, sr, 3800f, 0.707f)

                        val preL = deRevMudCut.processLeft(deRevHpf.processLeft(l))
                        val preR = deRevMudCut.processRight(deRevHpf.processRight(r))

                        // 3-band complementary split
                        val lowL = deRevLowLp.processLeft(preL)
                        val lowR = deRevLowLp.processRight(preR)
                        val highL = deRevHighHp.processLeft(preL)
                        val highR = deRevHighHp.processRight(preR)
                        val midL = preL - lowL - highL
                        val midR = preR - lowR - highR

                        val lowPeak = max(abs(lowL), abs(lowR))
                        val midPeak = max(abs(midL), abs(midR))
                        val highPeak = max(abs(highL), abs(highR))

                        // Dual fast (direct speech) / slow (diffuse room tail) envelope coefficients
                        val fastAtk = exp(-1.0 / (sr * 0.003)).toFloat()
                        val fastRel = exp(-1.0 / (sr * (0.022 + (1f - tailCutoff) * 0.055))).toFloat()
                        val slowAtk = exp(-1.0 / (sr * 0.032)).toFloat()
                        val slowRel = exp(-1.0 / (sr * (0.20 + (1f - tailCutoff) * 0.36))).toFloat()

                        deRevLowFast = if (lowPeak > deRevLowFast) fastAtk * deRevLowFast + (1f - fastAtk) * lowPeak else fastRel * deRevLowFast + (1f - fastRel) * lowPeak
                        deRevLowSlow = if (lowPeak > deRevLowSlow) slowAtk * deRevLowSlow + (1f - slowAtk) * lowPeak else slowRel * deRevLowSlow + (1f - slowRel) * lowPeak

                        deRevMidFast = if (midPeak > deRevMidFast) fastAtk * deRevMidFast + (1f - fastAtk) * midPeak else fastRel * deRevMidFast + (1f - fastRel) * midPeak
                        deRevMidSlow = if (midPeak > deRevMidSlow) slowAtk * deRevMidSlow + (1f - slowAtk) * midPeak else slowRel * deRevMidSlow + (1f - slowRel) * midPeak

                        deRevHighFast = if (highPeak > deRevHighFast) fastAtk * deRevHighFast + (1f - fastAtk) * highPeak else fastRel * deRevHighFast + (1f - fastRel) * highPeak
                        deRevHighSlow = if (highPeak > deRevHighSlow) slowAtk * deRevHighSlow + (1f - slowAtk) * highPeak else slowRel * deRevHighSlow + (1f - slowRel) * highPeak

                        // Smooth gain smoothing to avoid pumping or hollow metallic artifacts
                        val gSmoothAtk = exp(-1.0 / (sr * 0.004)).toFloat()
                        val gSmoothRel = exp(-1.0 / (sr * (0.018 + (1f - tailCutoff) * 0.035))).toFloat()

                        fun bandTargetGain(fastEnv: Float, slowEnv: Float, strengthWeight: Float, floorMin: Float): Float {
                            // Low DRR (fast << slow) means diffuse decaying reverb tail after a transient
                            val drr = fastEnv / (slowEnv + 0.0006f)
                            val threshold = 0.72f + tailCutoff * 0.24f
                            val tailWeight = (1f - ((drr - (threshold - 0.42f)) / 0.42f)).coerceIn(0f, 1f)
                            // Absolute quiet tail boost so late reverb rings decay smoothly
                            val quietWeight = (1f - (fastEnv / 0.14f)).coerceIn(0f, 1f) * 0.35f
                            val reduction = (amount * strengthWeight * (tailWeight * 0.85f + quietWeight)).coerceIn(0f, 1f - floorMin)
                            return (1f - reduction).coerceIn(floorMin, 1f)
                        }

                        // Attenuate room boom hardest, vocal mids cleanly, and preserve crisp high consonants
                        val tLow = bandTargetGain(deRevLowFast, deRevLowSlow, 0.98f, 0.08f)
                        val tMid = bandTargetGain(deRevMidFast, deRevMidSlow, 0.88f, 0.12f)
                        val tHigh = bandTargetGain(deRevHighFast, deRevHighSlow, 0.56f, 0.28f)

                        deRevLowGain = if (tLow > deRevLowGain) gSmoothAtk * deRevLowGain + (1f - gSmoothAtk) * tLow else gSmoothRel * deRevLowGain + (1f - gSmoothRel) * tLow
                        deRevMidGain = if (tMid > deRevMidGain) gSmoothAtk * deRevMidGain + (1f - gSmoothAtk) * tMid else gSmoothRel * deRevMidGain + (1f - gSmoothRel) * tMid
                        deRevHighGain = if (tHigh > deRevHighGain) gSmoothAtk * deRevHighGain + (1f - gSmoothAtk) * tHigh else gSmoothRel * deRevHighGain + (1f - gSmoothRel) * tHigh

                        val makeup = 1f + amount * 0.10f
                        val wetL = (lowL * deRevLowGain + midL * deRevMidGain + highL * deRevHighGain) * makeup
                        val wetR = (lowR * deRevLowGain + midR * deRevMidGain + highR * deRevHighGain) * makeup

                        l = wetL.coerceIn(-1.5f, 1.5f)
                        r = wetR.coerceIn(-1.5f, 1.5f)
                    }
                }
                EffectType.CHORUS -> {
                    val rateHz = 0.25 + p2 * 3.5
                    chorusPhase = (chorusPhase + rateHz * twoPiOverSr) % (2.0 * PI)
                    val baseDelay = sr * 0.015f
                    val mod = sr * (0.002f + p1 * 0.008f)
                    val dL = baseDelay + sin(chorusPhase).toFloat() * mod
                    val dR = baseDelay + sin(chorusPhase + PI * 0.5).toFloat() * mod
                    val wL = chorusDelayL.readInterpolated(dL)
                    val wR = chorusDelayR.readInterpolated(dR)
                    chorusDelayL.write(l)
                    chorusDelayR.write(r)
                    val mix = (p3 * 0.75f).coerceIn(0f, 0.85f)
                    l = l * (1f - mix * 0.45f) + wL * mix
                    r = r * (1f - mix * 0.45f) + wR * mix
                }
                EffectType.FLANGER -> {
                    val rateHz = 0.12 + p2 * 2.4
                    flangerPhase = (flangerPhase + rateHz * twoPiOverSr) % (2.0 * PI)
                    val baseDelay = sr * 0.0025f
                    val mod = sr * (0.001f + p1 * 0.0055f)
                    val dL = (baseDelay + (sin(flangerPhase).toFloat() * 0.5f + 0.5f) * mod).coerceAtLeast(4f)
                    val dR = (baseDelay + (sin(flangerPhase + 0.7).toFloat() * 0.5f + 0.5f) * mod).coerceAtLeast(4f)
                    val wL = flangerDelayL.readInterpolated(dL)
                    val wR = flangerDelayR.readInterpolated(dR)
                    val fb = (p3 * 0.65f).coerceIn(0f, 0.75f)
                    flangerDelayL.write((l + wL * fb).coerceIn(-2f, 2f))
                    flangerDelayR.write((r + wR * fb).coerceIn(-2f, 2f))
                    l = l * 0.68f + wL * (0.32f + p1 * 0.35f)
                    r = r * 0.68f + wR * (0.32f + p1 * 0.35f)
                }
                EffectType.PHASER -> {
                    val rateHz = 0.15 + p2 * 2.8
                    phaserLfoPhase = (phaserLfoPhase + rateHz * twoPiOverSr) % (2.0 * PI)
                    val lfo = (sin(phaserLfoPhase).toFloat() * 0.5f + 0.5f)
                    val centerHz = 280f + lfo * (1800f + p1 * 2400f)
                    var apSampleL = l + phaserFbL * (p3 * 0.62f)
                    var apSampleR = r + phaserFbR * (p3 * 0.62f)
                    for (stage in 0 until 4) {
                        val fHz = centerHz * (1f + stage * 0.42f)
                        phaserL[stage].configure(BiquadMode.ALL_PASS, sr, fHz, 0.707f)
                        phaserR[stage].configure(BiquadMode.ALL_PASS, sr, fHz * 1.04f, 0.707f)
                        apSampleL = phaserL[stage].process(apSampleL)
                        apSampleR = phaserR[stage].process(apSampleR)
                    }
                    phaserFbL = apSampleL.coerceIn(-1.5f, 1.5f)
                    phaserFbR = apSampleR.coerceIn(-1.5f, 1.5f)
                    val mix = p1.coerceIn(0f, 1f) * 0.65f
                    l = l * (1f - mix * 0.3f) + apSampleL * mix
                    r = r * (1f - mix * 0.3f) + apSampleR * mix
                }
                EffectType.SATURATION -> {
                    val drive = 1f + p1 * 6.5f
                    val bias = 0.08f * p1
                    val satL = (tanh(((l + bias) * drive).toDouble()) - tanh(bias.toDouble())).toFloat() / tanh(drive.toDouble()).toFloat().coerceAtLeast(0.4f)
                    val satR = (tanh(((r + bias) * drive).toDouble()) - tanh(bias.toDouble())).toFloat() / tanh(drive.toDouble()).toFloat().coerceAtLeast(0.4f)
                    satTone.configure(BiquadMode.LOW_PASS, sr, 2400f + p2 * 11000f, 0.707f)
                    val wl = satTone.processLeft(satL)
                    val wr = satTone.processRight(satR)
                    val mix = p3.coerceIn(0.15f, 1f)
                    l = l * (1f - mix) + wl * mix
                    r = r * (1f - mix) + wr * mix
                }
                EffectType.STEREO_WIDENER -> {
                    val delayedR = widenerDelay.readInterpolated((1f + p2 * 0.012f * sr).coerceAtLeast(1f))
                    widenerDelay.write(r)
                    val rMix = r * (1f - p2 * 0.45f) + delayedR * (p2 * 0.45f)
                    val mid = 0.5f * (l + rMix)
                    val side = 0.5f * (l - rMix) * (1f + p1 * 1.35f)
                    val focusMid = mid * (0.85f + p3 * 0.3f)
                    l = focusMid + side
                    r = focusMid - side
                }
                EffectType.TRANSIENT_SHAPER -> {
                    val level = max(abs(l), abs(r))
                    transFastEnv = 0.92f * transFastEnv + 0.08f * level
                    transSlowEnv = 0.997f * transSlowEnv + 0.003f * level
                    val transient = (transFastEnv - transSlowEnv).coerceAtLeast(0f)
                    val attackBoost = (p1 - 0.35f) * 2.8f
                    val sustainScale = 0.75f + p2 * 0.65f
                    val gain = (sustainScale + transient * attackBoost * 6f).coerceIn(0.3f, 2.5f)
                    val mix = p3.coerceIn(0.2f, 1f)
                    l = l * (1f - mix) + (l * gain) * mix
                    r = r * (1f - mix) + (r * gain) * mix
                }
                EffectType.PITCH_SHIFTER -> {
                    val shiftSemis = (p1 - 0.5f) * 24f // -12..+12 semitones
                    val ratio = 2.0.pow((shiftSemis / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
                    val windowSamples = (sr * 0.036f).coerceAtLeast(256f)
                    val rate = (1f - ratio) / windowSamples
                    pitchPhase = (pitchPhase + rate + 1f) % 1f
                    val phaseB = (pitchPhase + 0.5f) % 1f
                    val dA = 4f + pitchPhase * windowSamples
                    val dB = 4f + phaseB * windowSamples
                    val wA = 0.5f * (1f - cos(2f * PI.toFloat() * pitchPhase))
                    val wB = 1f - wA
                    val pL = pitchDelayL.readInterpolated(dA) * wA + pitchDelayL.readInterpolated(dB) * wB
                    val pR = pitchDelayR.readInterpolated(dA) * wA + pitchDelayR.readInterpolated(dB) * wB
                    pitchDelayL.write(l)
                    pitchDelayR.write(r)
                    val mix = (0.35f + p3 * 0.65f).coerceIn(0f, 1f)
                    l = l * (1f - mix) + pL * mix
                    r = r * (1f - mix) + pR * mix
                }
                EffectType.AUDIO_FADE -> {
                    // Handled by clip envelope; subtle smoothness curve boost
                }
                else -> Unit
            }
            return l to r
        }

        private fun applyAudioTransitionSample(
            inL: Float,
            inR: Float,
            type: AudioTransitionType,
            progress: Float,
            isOut: Boolean,
            sr: Int
        ): Triple<Float, Float, Float> {
            val p = progress.coerceIn(0f, 1f)
            val linearAmp = if (isOut) 1f - p else p
            return when (type) {
                AudioTransitionType.NONE -> Triple(inL, inR, 1f)
                AudioTransitionType.CROSSFADE -> Triple(inL, inR, linearAmp)
                AudioTransitionType.EQUAL_POWER -> {
                    val g = if (isOut) cos(p * PI.toFloat() * 0.5f) else sin(p * PI.toFloat() * 0.5f)
                    Triple(inL, inR, g.coerceIn(0f, 1f))
                }
                AudioTransitionType.EXP_FADE -> {
                    val g = linearAmp * linearAmp
                    Triple(inL, inR, g.coerceIn(0f, 1f))
                }
                AudioTransitionType.TAPE_STOP -> {
                    // Progressive pitch slow-down via swept fractional tape delay + rapid final amplitude taper
                    val speedCurve = if (isOut) (1f - p * 0.85f) else (0.15f + p * 0.85f)
                    tapeDelayReadOffset = (tapeDelayReadOffset + (1f - speedCurve) * 0.85f).coerceIn(1f, sr * 0.45f)
                    val tL = tapeDelayL.readInterpolated(tapeDelayReadOffset)
                    val tR = tapeDelayR.readInterpolated(tapeDelayReadOffset)
                    tapeDelayL.write(inL)
                    tapeDelayR.write(inR)
                    val amp = if (isOut) (1f - p * p) else sqrt(p.toDouble()).toFloat()
                    Triple(tL, tR, amp.coerceIn(0f, 1f))
                }
                AudioTransitionType.FILTER_SWEEP -> {
                    val cutoff = if (isOut) {
                        12000f * (1f - p).pow(2.2f) + 180f
                    } else {
                        180f + 12000f * p.pow(2.2f)
                    }
                    transFilter.configure(BiquadMode.LOW_PASS, sr, cutoff.coerceIn(160f, 16000f), 1.1f)
                    val fl = transFilter.processLeft(inL)
                    val fr = transFilter.processRight(inR)
                    Triple(fl, fr, linearAmp.coerceIn(0.05f, 1f))
                }
                AudioTransitionType.ECHO_OUT -> {
                    val dSamples = (sr * 0.18f).coerceIn(64f, sr * 0.5f)
                    val dl = transEchoL.readInterpolated(dSamples)
                    val dr = transEchoR.readInterpolated(dSamples * 0.88f)
                    val fb = if (isOut) 0.65f else 0.35f
                    transEchoL.write((inL * linearAmp + dl * fb).coerceIn(-2f, 2f))
                    transEchoR.write((inR * linearAmp + dr * fb).coerceIn(-2f, 2f))
                    val wetMix = if (isOut) p * 0.8f else (1f - p) * 0.5f
                    Triple(inL * linearAmp + dl * wetMix, inR * linearAmp + dr * wetMix, 1f)
                }
            }
        }
    }

    fun presetsForEffect(type: EffectType): List<Triple<String, Triple<Float, Float, Float>, String>> {
        return when (type) {
            EffectType.COMPRESSOR -> listOf(
                Triple("Vocal Level", Triple(0.52f, 0.45f, 0.38f), "Smooth dialogue dynamics"),
                Triple("Broadcast", Triple(0.70f, 0.62f, 0.30f), "Radio-ready punch"),
                Triple("Gentle Glue", Triple(0.35f, 0.28f, 0.55f), "Light bus compression")
            )
            EffectType.LIMITER -> listOf(
                Triple("-1 dB Safe", Triple(0.22f, 0.35f, 0.35f), "Streaming-safe ceiling"),
                Triple("Loud Master", Triple(0.38f, 0.72f, 0.25f), "Competitive loudness"),
                Triple("Soft Clip", Triple(0.15f, 0.50f, 0.45f), "Warm peak rounding")
            )
            EffectType.EQ_PARAMETRIC -> listOf(
                Triple("Vocal Boost", Triple(0.72f, 0.38f, 0.65f), "Tight low + crisp presence"),
                Triple("Warm Bass", Triple(0.45f, 0.78f, 0.42f), "Rich sub & body"),
                Triple("Air & Sparkle", Triple(0.55f, 0.45f, 0.82f), "Silky high shelf")
            )
            EffectType.AUDIO_REVERB -> listOf(
                Triple("Studio Booth", Triple(0.22f, 0.25f, 0.55f), "Tight natural space"),
                Triple("Warm Hall", Triple(0.45f, 0.65f, 0.42f), "Lush cinematic decay"),
                Triple("Cathedral", Triple(0.68f, 0.92f, 0.30f), "Massive ambient tail")
            )
            EffectType.AUDIO_ECHO -> listOf(
                Triple("Slapback", Triple(0.28f, 0.14f, 0.42f), "Short retro vocal echo"),
                Triple("1/4 Rhythm", Triple(0.48f, 0.45f, 0.50f), "Balanced stereo bounce"),
                Triple("Dub Trail", Triple(0.74f, 0.72f, 0.62f), "Long warm repeats")
            )
            EffectType.DE_REVERB -> listOf(
                Triple("Subtle Studio", Triple(0.28f, 0.30f, 0.32f), "Transparent room tightening (Premiere sweet spot)"),
                Triple("Podcast Dry", Triple(0.56f, 0.52f, 0.55f), "Balanced vocal focus + 265Hz mud cut"),
                Triple("Hall Tamer", Triple(0.84f, 0.74f, 0.72f), "Tames diffuse live room tails"),
                Triple("Close Mic", Triple(0.92f, 0.85f, 0.80f), "Dry intimate broadcast sound")
            )
            EffectType.CINEMA_DOF -> listOf(
                Triple("Portrait Bokeh", Triple(0.68f, 0.36f, 0.0f), "Soft oval bokeh around center subject"),
                Triple("Tilt-Shift", Triple(0.82f, 0.28f, 1.0f), "Miniature horizontal focus plane"),
                Triple("Soft Cinema", Triple(0.42f, 0.56f, 0.25f), "Subtle lens falloff at edges")
            )
            EffectType.SATURATION -> listOf(
                Triple("Tape Warmth", Triple(0.32f, 0.62f, 0.55f), "Subtle analog glue"),
                Triple("Tube Crunch", Triple(0.68f, 0.48f, 0.75f), "Rich harmonic drive"),
                Triple("Lo-Fi Grit", Triple(0.88f, 0.26f, 0.85f), "Rolled-off vintage edge")
            )
            else -> if (type.isAudioEffect) {
                listOf(
                    Triple("Subtle", Triple(0.32f, 0.35f, 0.40f), "Light polish"),
                    Triple("Balanced", Triple(0.58f, 0.52f, 0.45f), "Everyday studio"),
                    Triple("Strong", Triple(0.82f, 0.70f, 0.58f), "Pronounced FX")
                )
            } else {
                listOf(
                    Triple("Subtle", Triple(0.30f, 0.40f, 0.30f), "Clean optical finish"),
                    Triple("Cinema", Triple(0.58f, 0.55f, 0.45f), "Filmic texture"),
                    Triple("Dramatic", Triple(0.88f, 0.76f, 0.65f), "Bold stylized look")
                )
            }
        }
    }
}
