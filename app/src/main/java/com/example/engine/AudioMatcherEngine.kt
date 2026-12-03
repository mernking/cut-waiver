package com.example.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.example.model.TimelineClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * DSP Audio Sync / Matching Engine.
 * Aligns an externally recorded audio clip to a target video/audio clip by computing
 * normalized cross-correlation over RMS energy envelopes and returning the optimal
 * timeline start time + confidence score.
 */
object AudioMatcherEngine {

    const val ENVELOPE_BUCKET_MS = 20L

    data class AudioMatchResult(
        val offsetMs: Long,
        val targetStartMs: Long,
        val confidence: Float
    )

    /**
     * Pure-Kotlin normalized cross-correlation between [referenceEnv] (anchored at ref[0])
     * and [targetEnv] (the external audio clip being shifted).
     * Positive lag means target audio starts LATER than reference by lagMs;
     * negative lag means target audio starts EARLIER (or matched inside reference).
     */
    fun computeBestOffsetMs(
        referenceEnv: FloatArray,
        targetEnv: FloatArray,
        bucketMs: Long = ENVELOPE_BUCKET_MS,
        maxLagMs: Long = 60_000L
    ): Pair<Long, Float> {
        if (referenceEnv.size < 4 || targetEnv.size < 4) return 0L to 0f

        val maxLagBuckets = (maxLagMs / bucketMs).toInt()
            .coerceAtMost(maxOf(referenceEnv.size, targetEnv.size) - 2)
            .coerceAtLeast(1)

        // Subtract mean so constant background floor does not dominate correlation
        val refMean = referenceEnv.average().toFloat()
        val tgtMean = targetEnv.average().toFloat()
        val refZ = FloatArray(referenceEnv.size) { referenceEnv[it] - refMean }
        val tgtZ = FloatArray(targetEnv.size) { targetEnv[it] - tgtMean }

        var bestLag = 0
        var bestCorr = -1f

        for (lag in -maxLagBuckets..maxLagBuckets) {
            // Overlap indices: ref[i] aligns with tgt[i - lag]
            val startI = maxOf(0, lag)
            val endI = minOf(refZ.size, tgtZ.size + lag)
            val overlap = endI - startI
            if (overlap < 6) continue

            var dot = 0.0
            var refSq = 0.0
            var tgtSq = 0.0
            for (i in startI until endI) {
                val r = refZ[i].toDouble()
                val t = tgtZ[i - lag].toDouble()
                dot += r * t
                refSq += r * r
                tgtSq += t * t
            }
            val denom = sqrt(refSq * tgtSq)
            if (denom <= 1e-6) continue
            val corr = (dot / denom).toFloat()
            // Require meaningful overlap fraction so tiny edge spikes don't outscore real alignment
            val overlapWeight = (overlap.toFloat() / minOf(refZ.size, tgtZ.size).coerceAtLeast(1))
                .coerceIn(0.25f, 1f)
            val weighted = corr * (0.65f + 0.35f * overlapWeight)
            if (weighted > bestCorr) {
                bestCorr = weighted
                bestLag = lag
            }
        }

        return (bestLag * bucketMs) to bestCorr.coerceIn(0f, 1f)
    }

    suspend fun matchAudioClipToReference(
        context: Context,
        audioClip: TimelineClip,
        referenceClip: TimelineClip
    ): AudioMatchResult = withContext(Dispatchers.Default) {
        val refEnv = extractEnergyEnvelope(referenceClip)
        val tgtEnv = extractEnergyEnvelope(audioClip)
        val (lagMs, confidence) = computeBestOffsetMs(refEnv, tgtEnv)
        val newStart = (referenceClip.startTimeMs + lagMs).coerceAtLeast(0L)
        AudioMatchResult(
            offsetMs = lagMs,
            targetStartMs = newStart,
            confidence = confidence
        )
    }

    private fun extractEnergyEnvelope(clip: TimelineClip): FloatArray {
        val path = Uri.parse(clip.uriString).path
        val file = if (!path.isNullOrBlank()) File(path) else null
        if (file != null && file.exists()) {
            val fromFile = if (file.extension.equals("wav", true)) {
                extractWavEnvelope(file, clip.trimStartMs, clip.durationMs)
            } else {
                extractMediaCodecEnvelope(file, clip.trimStartMs, clip.durationMs)
            }
            if (fromFile.size >= 8) return fromFile
        }
        // Fallback to cached waveformPeaks resampled to uniform envelope size
        if (clip.waveformPeaks.size >= 4) {
            val expectedBuckets = (clip.durationMs / ENVELOPE_BUCKET_MS).toInt().coerceIn(8, 3000)
            val peaks = clip.waveformPeaks
            return FloatArray(expectedBuckets) { idx ->
                val pIdx = ((idx.toFloat() / expectedBuckets) * peaks.size).toInt().coerceIn(0, peaks.lastIndex)
                peaks[pIdx]
            }
        }
        return FloatArray(0)
    }

    private fun extractWavEnvelope(file: File, trimStartMs: Long, durationMs: Long): FloatArray {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                if (fis.read(header) < 12) return FloatArray(0)
                if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return FloatArray(0)

                var channels = 2
                var sampleRate = 44100
                var bitsPerSample = 16
                var dataBytes = 0L
                val chunk = ByteArray(8)
                while (fis.read(chunk) == 8) {
                    val id = String(chunk, 0, 4)
                    val sz = ByteBuffer.wrap(chunk, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (id == "fmt ") {
                        val fmt = ByteArray(sz.toInt().coerceIn(16, 256))
                        if (fis.read(fmt) < 16) return FloatArray(0)
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        bb.short
                        channels = bb.short.toInt().coerceIn(1, 8)
                        sampleRate = bb.int.coerceAtLeast(8000)
                        bb.int; bb.short
                        bitsPerSample = bb.short.toInt().coerceIn(8, 32)
                        val extra = sz - fmt.size
                        if (extra > 0) fis.skip(extra)
                    } else if (id == "data") {
                        dataBytes = sz
                        break
                    } else if (sz > 0) {
                        fis.skip(sz)
                    }
                }
                if (dataBytes <= 0L || bitsPerSample != 16) return FloatArray(0)

                val frameBytes = channels * 2
                val skipBytes = ((trimStartMs * sampleRate) / 1000L) * frameBytes
                if (skipBytes > 0L) fis.skip(minOf(skipBytes, dataBytes))
                val maxReadMs = durationMs.coerceIn(500L, 120_000L)
                val targetFrames = ((maxReadMs * sampleRate) / 1000L).toInt().coerceAtLeast(1)
                val framesPerBucket = ((sampleRate * ENVELOPE_BUCKET_MS) / 1000L).toInt().coerceAtLeast(1)
                val numBuckets = (targetFrames / framesPerBucket).coerceIn(1, 6000)
                val out = FloatArray(numBuckets)

                val ioBuf = ByteArray(framesPerBucket * frameBytes)
                for (b in 0 until numBuckets) {
                    val read = fis.read(ioBuf)
                    if (read <= 0) break
                    var sumSq = 0.0
                    var cnt = 0
                    var p = 0
                    while (p + frameBytes <= read) {
                        val sample = (((ioBuf[p + 1].toInt()) shl 8) or (ioBuf[p].toInt() and 0xFF)).toShort() / 32768f
                        sumSq += sample * sample
                        cnt++
                        p += frameBytes
                    }
                    out[b] = if (cnt > 0) sqrt(sumSq / cnt).toFloat() else 0f
                }
                out
            }
        }.getOrDefault(FloatArray(0))
    }

    private fun extractMediaCodecEnvelope(file: File, trimStartMs: Long, durationMs: Long): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) { audioIdx = i; format = f; break }
            }
            if (audioIdx < 0 || format == null) return FloatArray(0)
            extractor.selectTrack(audioIdx)
            if (trimStartMs > 0L) extractor.seekTo(trimStartMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(0)
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8) else 2
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000) else 44100
            var encoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val maxDurationUs = durationMs.coerceIn(500L, 120_000L) * 1000L
            val endUs = trimStartMs * 1000L + maxDurationUs
            var framesPerBucket = ((sampleRate * ENVELOPE_BUCKET_MS) / 1000L).toInt().coerceAtLeast(1)

            val buckets = ArrayList<Float>(1024)
            var curSq = 0.0
            var curCnt = 0
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false

            while (!outDone && buckets.size < 6000) {
                if (!inDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)
                        if (buf != null) {
                            val sz = extractor.readSampleData(buf, 0)
                            val ts = extractor.sampleTime
                            if (sz < 0 || ts > endUs) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, ts, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        framesPerBucket = ((sampleRate * ENVELOPE_BUCKET_MS) / 1000L).toInt().coerceAtLeast(1)
                    }
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N && of.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        encoding = of.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                } else if (outIdx >= 0) {
                    val buf = codec.getOutputBuffer(outIdx)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        buf.order(ByteOrder.LITTLE_ENDIAN)
                        val isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT
                        val frames = (info.size / if (isFloat) 4 else 2) / channels
                        for (f in 0 until frames) {
                            val s = if (isFloat) buf.float.coerceIn(-1f, 1f) else (buf.short / 32768f)
                            for (ex in 1 until channels) {
                                if (isFloat) buf.float else buf.short
                            }
                            curSq += abs(s * s)
                            curCnt++
                            if (curCnt >= framesPerBucket) {
                                buckets.add(sqrt(curSq / curCnt).toFloat())
                                curSq = 0.0
                                curCnt = 0
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                }
            }
            if (curCnt > 0) buckets.add(sqrt(curSq / curCnt).toFloat())
            buckets.toFloatArray()
        } catch (_: Throwable) {
            FloatArray(0)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}
