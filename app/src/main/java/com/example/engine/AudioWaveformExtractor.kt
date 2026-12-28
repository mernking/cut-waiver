package com.example.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Streaming & Multi-Window Seek-Sampling PCM waveform extractor.
 * - Direct RIFF/WAV PCM parser (8/16/24/32-bit) for instant zero-codec extraction
 * - Linear MediaCodec decode for short clips (<= 28s) and fast 240-window seek-sampling for long tracks (minutes to hours)
 * - Supports both local file:// paths and content:// URIs when [Context] is provided
 */
object AudioWaveformExtractor {

    const val DEFAULT_BUCKETS_PER_SEC = 120
    const val MIN_WAVEFORM_BUCKETS = 32
    const val MAX_WAVEFORM_BUCKETS = 4096
    const val MAX_SEEK_WINDOWS = 480

    private val peakCache = ConcurrentHashMap<String, List<Float>>()

    internal fun computeTargetBuckets(durationMs: Long, bucketsPerSec: Int = DEFAULT_BUCKETS_PER_SEC): Int =
        ((durationMs.coerceAtLeast(50L) / 1000.0) * bucketsPerSec.coerceAtLeast(1))
            .roundToInt()
            .coerceIn(MIN_WAVEFORM_BUCKETS, MAX_WAVEFORM_BUCKETS)

    fun getCached(uriString: String): List<Float>? {
        val key = Uri.parse(uriString).path?.takeIf { it.isNotBlank() } ?: uriString
        return peakCache[key] ?: peakCache[uriString]
    }

    suspend fun extractPeaks(
        uriString: String,
        durationMsHint: Long = 5000L,
        bucketsPerSec: Int = DEFAULT_BUCKETS_PER_SEC,
        context: Context? = null
    ): List<Float> = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext emptyList()
        val parsed = Uri.parse(uriString)
        val path = parsed.path
        val cacheKey = if (!path.isNullOrBlank() && File(path).exists()) path else uriString

        val localFile = path?.let { File(it) }?.takeIf { it.exists() && it.length() > 44L }
        if (localFile == null && context == null) return@withContext emptyList()

        val actualDurMs = resolveActualDurationMs(localFile, parsed, context, durationMsHint)
        val targetBuckets = computeTargetBuckets(actualDurMs, bucketsPerSec)
        peakCache[cacheKey]?.takeIf { it.size >= (targetBuckets * 0.85f).toInt() }?.let { return@withContext it }

        val peaks = if (localFile != null && localFile.extension.equals("wav", ignoreCase = true)) {
            extractFromWavFile(localFile, targetBuckets).ifEmpty {
                extractWithMediaCodec(localFile, parsed, context, actualDurMs, targetBuckets)
            }
        } else {
            extractWithMediaCodec(localFile, parsed, context, actualDurMs, targetBuckets)
        }

        if (peaks.isNotEmpty() && peaks.any { it > 0.001f }) {
            peakCache[cacheKey] = peaks
        }
        peaks
    }

    private fun resolveActualDurationMs(
        localFile: File?,
        uri: Uri,
        context: Context?,
        hintMs: Long
    ): Long {
        if (hintMs >= 15_000L) return hintMs
        val mmr = MediaMetadataRetriever()
        val mmrDur = try {
            if (localFile != null) {
                mmr.setDataSource(localFile.absolutePath)
            } else if (context != null) {
                mmr.setDataSource(context, uri)
            } else null
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
        val probed = mmrDur ?: AudioDecoderSupport.probeAudioDurationMs(localFile, uri, context)
        return probed?.takeIf { it > 0L } ?: hintMs.coerceAtLeast(50L)
    }

    /**
     * Direct RIFF/WAV PCM parser: reads frames sequentially across all channels in O(1) memory.
     */
    fun extractFromWavFile(file: File, targetBuckets: Int = 240): List<Float> {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                if (fis.read(header) < 12) return emptyList()
                val riff = String(header, 0, 4)
                val wave = String(header, 8, 4)
                if (riff != "RIFF" || wave != "WAVE") return emptyList()

                var channels = 2
                var bitsPerSample = 16
                var dataBytesRemaining = 0L
                val chunkHeader = ByteArray(8)

                while (fis.read(chunkHeader) == 8) {
                    val id = String(chunkHeader, 0, 4)
                    val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (id == "fmt ") {
                        val fmtBuf = ByteArray(size.toInt().coerceIn(16, 256))
                        if (fis.read(fmtBuf) < 16) return emptyList()
                        val bb = ByteBuffer.wrap(fmtBuf).order(ByteOrder.LITTLE_ENDIAN)
                        bb.short // audioFormat
                        channels = bb.short.toInt().coerceIn(1, 8)
                        bb.int // sampleRate
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt().coerceIn(8, 32)
                        val extra = size - fmtBuf.size
                        if (extra > 0) fis.skip(extra)
                    } else if (id == "data") {
                        dataBytesRemaining = size
                        break
                    } else {
                        if (size > 0) fis.skip(size)
                    }
                }

                val bytesPerSample = when (bitsPerSample) {
                    8 -> 1
                    16 -> 2
                    24 -> 3
                    32 -> 4
                    else -> return emptyList()
                }
                if (dataBytesRemaining <= 0L) return emptyList()
                val frameBytes = channels * bytesPerSample
                val totalFrames = (dataBytesRemaining / frameBytes).coerceAtLeast(1L)
                val bucketCount = targetBuckets.coerceIn(8, MAX_WAVEFORM_BUCKETS)
                val sumSq = DoubleArray(bucketCount)
                val peakBuf = FloatArray(bucketCount)
                val counts = IntArray(bucketCount)

                val buffer = ByteArray(32 * 1024)
                var frameCursor = 0L
                var bytesReadTotal = 0L

                while (bytesReadTotal < dataBytesRemaining) {
                    val toRead = minOf(buffer.size.toLong(), dataBytesRemaining - bytesReadTotal).toInt()
                    val read = fis.read(buffer, 0, toRead)
                    if (read <= 0) break
                    bytesReadTotal += read

                    val usable = (read / frameBytes) * frameBytes
                    var pos = 0
                    while (pos + frameBytes <= usable) {
                        var monoAbsMax = 0f
                        var monoSum = 0.0
                        for (ch in 0 until channels) {
                            val idx = pos + ch * bytesPerSample
                            val sample = when (bytesPerSample) {
                                1 -> ((buffer[idx].toInt() and 0xFF) - 128) / 128.0
                                2 -> {
                                    val lo = buffer[idx].toInt() and 0xFF
                                    val hi = buffer[idx + 1].toInt()
                                    ((hi shl 8) or lo).toShort().toDouble() / 32768.0
                                }
                                3 -> {
                                    val b0 = buffer[idx].toInt() and 0xFF
                                    val b1 = buffer[idx + 1].toInt() and 0xFF
                                    val b2 = buffer[idx + 2].toInt()
                                    ((b2 shl 16) or (b1 shl 8) or b0).toDouble() / 8388608.0
                                }
                                else -> {
                                    val b0 = buffer[idx].toInt() and 0xFF
                                    val b1 = buffer[idx + 1].toInt() and 0xFF
                                    val b2 = buffer[idx + 2].toInt() and 0xFF
                                    val b3 = buffer[idx + 3].toInt()
                                    ((b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0).toDouble() / 2147483648.0
                                }
                            }
                            monoSum += sample
                            val a = abs(sample.toFloat())
                            if (a > monoAbsMax) monoAbsMax = a
                        }
                        val mono = monoSum / channels
                        val bucket = ((frameCursor * bucketCount) / totalFrames)
                            .toInt()
                            .coerceIn(0, bucketCount - 1)
                        sumSq[bucket] += mono * mono
                        if (monoAbsMax > peakBuf[bucket]) peakBuf[bucket] = monoAbsMax
                        counts[bucket]++
                        frameCursor++
                        pos += frameBytes
                    }
                }

                normalizeAmplitudeBuckets(sumSq, peakBuf, counts)
            }
        }.getOrElse { emptyList() }
    }

    private fun extractWithMediaCodec(
        localFile: File?,
        uri: Uri,
        context: Context?,
        durationMsHint: Long,
        targetBuckets: Int
    ): List<Float> {
        val platformResult = extractUsingContainerExtractor(
            extractor = AudioDecoderSupport.openPlatformExtractor(localFile, uri, context),
            durationMsHint = durationMsHint,
            targetBuckets = targetBuckets
        )
        if (platformResult.any { it > 0.001f }) return platformResult

        // Fallback to Media3 MediaExtractorCompat (handles .opus, .ogg, Matroska, variable-ID3 .mp3, etc.)
        val m3Result = extractUsingContainerExtractor(
            extractor = AudioDecoderSupport.openMedia3Extractor(localFile, uri, context),
            durationMsHint = durationMsHint,
            targetBuckets = targetBuckets
        )
        return if (m3Result.any { it > 0.001f }) m3Result else platformResult
    }

    private fun extractUsingContainerExtractor(
        extractor: AudioContainerExtractor?,
        durationMsHint: Long,
        targetBuckets: Int
    ): List<Float> {
        if (extractor == null) return emptyList()
        var codec: MediaCodec? = null
        return try {
            val (_, format) = AudioDecoderSupport.selectFirstAudioTrack(extractor) ?: return emptyList()
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val formatDurUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).takeIf { it > 0L }
            } else null
            val durationUs = (formatDurUs ?: (durationMsHint.coerceAtLeast(50L) * 1000L)).coerceAtLeast(50_000L)

            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else 44100
            var pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bucketCount = targetBuckets.coerceIn(16, MAX_WAVEFORM_BUCKETS)
            val sumSq = DoubleArray(bucketCount)
            val peakBuf = FloatArray(bucketCount)
            val counts = IntArray(bucketCount)
            val info = MediaCodec.BufferInfo()

            // For long tracks (> 28s), attempt multi-window seek-sampling first with proper Opus pre-roll drain
            if (durationUs > 28_000_000L) {
                val windowCount = min(bucketCount, MAX_SEEK_WINDOWS)
                for (win in 0 until windowCount) {
                    val targetUs = ((win.toLong() * durationUs) / windowCount.coerceAtLeast(1))
                    extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    runCatching { codec.flush() }

                    var packetsFed = 0
                    var decodedBuffers = 0
                    var tries = 0
                    var eosHit = false
                    while (decodedBuffers < 3 && tries++ < 56 && !eosHit) {
                        var fedThisIter = false
                        if (packetsFed < 14) {
                            val inIdx = codec.dequeueInputBuffer(3_500L)
                            if (inIdx >= 0) {
                                val inBuf = codec.getInputBuffer(inIdx)
                                if (inBuf != null) {
                                    val sz = extractor.readSampleData(inBuf, 0)
                                    if (sz < 0) {
                                        codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        packetsFed = 99
                                    } else {
                                        codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime.coerceAtLeast(targetUs), 0)
                                        extractor.advance()
                                        packetsFed++
                                    }
                                    fedThisIter = true
                                }
                            }
                        }
                        while (true) {
                            val outIdx = codec.dequeueOutputBuffer(info, if (fedThisIter) 1_000L else 4_500L)
                            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                val outFmt = codec.outputFormat
                                if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                                }
                                if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                    sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                                }
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                    pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                }
                            } else if (outIdx >= 0) {
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null && info.size > 0) {
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    val ptsUs = if (info.presentationTimeUs >= 0L) info.presentationTimeUs else targetUs
                                    accumulatePcmBuffer(
                                        buf = outBuf,
                                        size = info.size,
                                        channels = channelCount,
                                        sampleRate = sampleRate,
                                        pcmEncoding = pcmEncoding,
                                        basePtsUs = ptsUs,
                                        durationUs = durationUs,
                                        sumSq = sumSq,
                                        peakBuf = peakBuf,
                                        counts = counts
                                    )
                                    decodedBuffers++
                                }
                                codec.releaseOutputBuffer(outIdx, false)
                                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    eosHit = true
                                    break
                                }
                            } else {
                                break
                            }
                        }
                    }
                }
                val populated = counts.count { it > 0 }
                val peakMax = peakBuf.maxOrNull() ?: 0f
                if (populated >= 8 && peakMax > 0.001f) {
                    interpolateEmptyBuckets(sumSq, peakBuf, counts)
                    return normalizeAmplitudeBuckets(sumSq, peakBuf, counts)
                }
                // Seek-sampling yielded empty/sparse results (common on Ogg/Opus pre-skip or unindexed files):
                // reset and stream linearly from 0 in O(1) memory!
                sumSq.fill(0.0)
                peakBuf.fill(0f)
                counts.fill(0)
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                runCatching { codec.flush() }
            }

            // Streaming linear O(1)-memory decode pass
            var isInputDone = false
            var isOutputDone = false
            var idle = 0
            while (!isOutputDone && idle < 180) {
                var progressed = false
                if (!isInputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                isInputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                            progressed = true
                        }
                    }
                }

                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(info, if (progressed) 1_000L else 8_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        progressed = true
                    } else if (outIdx >= 0) {
                        progressed = true
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            accumulatePcmBuffer(
                                buf = outBuf,
                                size = info.size,
                                channels = channelCount,
                                sampleRate = sampleRate,
                                pcmEncoding = pcmEncoding,
                                basePtsUs = info.presentationTimeUs.coerceAtLeast(0L),
                                durationUs = durationUs,
                                sumSq = sumSq,
                                peakBuf = peakBuf,
                                counts = counts
                            )
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            isOutputDone = true
                            break
                        }
                    } else {
                        break
                    }
                }
                if (progressed) idle = 0 else idle++
            }
            interpolateEmptyBuckets(sumSq, peakBuf, counts)
            normalizeAmplitudeBuckets(sumSq, peakBuf, counts)
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun accumulatePcmToBucketRange(
        buf: ByteBuffer,
        size: Int,
        channels: Int,
        pcmEncoding: Int,
        targetBucket: Int,
        nextBucket: Int,
        sumSq: DoubleArray,
        peakBuf: FloatArray,
        counts: IntArray
    ) {
        buf.order(ByteOrder.LITTLE_ENDIAN)
        val basePos = buf.position()
        val sampleBytes = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            22 /* ENCODING_PCM_32BIT */ -> 4
            21 /* ENCODING_PCM_24BIT_PACKED */ -> 3
            else -> 2
        }
        val totalFrames = (size / (sampleBytes * channels)).coerceAtLeast(1)
        val spanBuckets = (nextBucket - targetBucket).coerceAtLeast(1)
        var frameIdx = 0
        while (frameIdx < totalFrames) {
            var monoSum = 0.0
            var peak = 0f
            for (ch in 0 until channels) {
                val off = basePos + (frameIdx * channels + ch) * sampleBytes
                val sample = when (sampleBytes) {
                    1 -> ((buf.get(off).toInt() and 0xFF) - 128) / 128.0
                    4 -> if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        buf.getFloat(off).toDouble().coerceIn(-1.0, 1.0)
                    } else {
                        buf.getInt(off).toDouble() / 2147483648.0
                    }
                    3 -> {
                        val b0 = buf.get(off).toInt() and 0xFF
                        val b1 = buf.get(off + 1).toInt() and 0xFF
                        val b2 = buf.get(off + 2).toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0).toDouble() / 8388608.0
                    }
                    else -> buf.getShort(off).toDouble() / 32768.0
                }
                monoSum += sample
                val a = abs(sample.toFloat())
                if (a > peak) peak = a
            }
            val mono = monoSum / channels
            val bucket = (targetBucket + (frameIdx * spanBuckets) / totalFrames).coerceIn(0, sumSq.lastIndex)
            sumSq[bucket] += mono * mono
            if (peak > peakBuf[bucket]) peakBuf[bucket] = peak
            counts[bucket]++
            frameIdx++
        }
    }

    private fun interpolateEmptyBuckets(sumSq: DoubleArray, peakBuf: FloatArray, counts: IntArray) {
        var lastGood = -1
        for (i in counts.indices) {
            if (counts[i] > 0) {
                if (lastGood in 0 until i - 1) {
                    val gap = i - lastGood
                    for (j in lastGood + 1 until i) {
                        val frac = (j - lastGood).toFloat() / gap.toFloat()
                        peakBuf[j] = peakBuf[lastGood] * (1f - frac) + peakBuf[i] * frac
                        val sL = sumSq[lastGood] / counts[lastGood]
                        val sR = sumSq[i] / counts[i]
                        sumSq[j] = sL * (1.0 - frac) + sR * frac
                        counts[j] = 1
                    }
                }
                lastGood = i
            }
        }
    }

    private fun accumulatePcmBuffer(
        buf: ByteBuffer,
        size: Int,
        channels: Int,
        sampleRate: Int,
        pcmEncoding: Int,
        basePtsUs: Long,
        durationUs: Long,
        sumSq: DoubleArray,
        peakBuf: FloatArray,
        counts: IntArray
    ) {
        buf.order(ByteOrder.LITTLE_ENDIAN)
        val bucketCount = sumSq.size
        val basePos = buf.position()
        val sampleBytes = when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_8BIT -> 1
            AudioFormat.ENCODING_PCM_FLOAT -> 4
            22 /* ENCODING_PCM_32BIT */ -> 4
            21 /* ENCODING_PCM_24BIT_PACKED */ -> 3
            else -> 2
        }
        val totalFrames = size / (sampleBytes * channels)
        var frameIdx = 0L
        while (frameIdx < totalFrames) {
            var monoSum = 0.0
            var peak = 0f
            for (ch in 0 until channels) {
                val off = basePos + ((frameIdx.toInt() * channels + ch) * sampleBytes)
                val sample = when (sampleBytes) {
                    1 -> ((buf.get(off).toInt() and 0xFF) - 128) / 128.0
                    4 -> if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
                        buf.getFloat(off).toDouble().coerceIn(-1.0, 1.0)
                    } else {
                        buf.getInt(off).toDouble() / 2147483648.0
                    }
                    3 -> {
                        val b0 = buf.get(off).toInt() and 0xFF
                        val b1 = buf.get(off + 1).toInt() and 0xFF
                        val b2 = buf.get(off + 2).toInt()
                        ((b2 shl 16) or (b1 shl 8) or b0).toDouble() / 8388608.0
                    }
                    else -> buf.getShort(off).toDouble() / 32768.0
                }
                monoSum += sample
                val a = abs(sample.toFloat())
                if (a > peak) peak = a
            }
            val mono = monoSum / channels
            val framePtsUs = basePtsUs + (frameIdx * 1_000_000L) / sampleRate
            val bucket = ((framePtsUs * bucketCount) / durationUs).toInt().coerceIn(0, bucketCount - 1)
            sumSq[bucket] += mono * mono
            if (peak > peakBuf[bucket]) peakBuf[bucket] = peak
            counts[bucket]++
            frameIdx++
        }
    }

    /**
     * Combines transient peak + RMS energy per bucket and preserves true zero for silent buckets.
     */
    fun normalizeAmplitudeBuckets(
        sumSq: DoubleArray,
        peakBuf: FloatArray,
        counts: IntArray
    ): List<Float> {
        val raw = FloatArray(sumSq.size)
        var maxScore = 0.0001f
        for (i in sumSq.indices) {
            if (counts[i] <= 0) {
                raw[i] = 0f
                continue
            }
            val rms = sqrt(sumSq[i] / counts[i]).toFloat()
            val peak = peakBuf.getOrElse(i) { rms }
            val score = (peak * 0.65f + rms * 0.35f).coerceIn(0f, 1f)
            raw[i] = score
            if (score > maxScore) maxScore = score
        }
        return raw.map { v ->
            if (v <= 0.0005f) 0f
            else {
                val norm = (v / maxScore).coerceIn(0f, 1f)
                sqrt(norm.toDouble()).toFloat().coerceIn(0f, 1f)
            }
        }
    }

    /**
     * Slices a clip's source waveform according to [trimStartMs], [clipDurationMs], [speed], and [sourceDurationMs]
     * so trimmed/split audio clips render the exact visual section of their audio wave while preserving silence.
     */
    fun sliceWaveformForClip(
        sourcePeaks: List<Float>,
        trimStartMs: Long,
        clipDurationMs: Long,
        speed: Float,
        sourceDurationMs: Long,
        targetBars: Int
    ): List<Float> {
        if (targetBars <= 0 || sourcePeaks.isEmpty()) return emptyList()
        val safeSourceDur = sourceDurationMs.coerceAtLeast(1L).toFloat()
        val startFrac = (trimStartMs.toFloat() / safeSourceDur).coerceIn(0f, 1f)
        val spanSourceMs = (clipDurationMs.toFloat() * speed.coerceIn(0.25f, 3f)).coerceAtLeast(1f)
        val endFrac = ((trimStartMs + spanSourceMs) / safeSourceDur).coerceIn(startFrac, 1f)

        val n = sourcePeaks.size
        val startIdx = startFrac * (n - 1)
        val endIdx = endFrac * (n - 1)
        val spanIdx = (endIdx - startIdx).coerceAtLeast(0f)

        return List(targetBars) { bar ->
            val t = if (targetBars == 1) 0f else bar.toFloat() / (targetBars - 1)
            val srcPos = (startIdx + t * spanIdx).coerceIn(0f, (n - 1).toFloat())
            val i0 = srcPos.toInt()
            val i1 = (i0 + 1).coerceAtMost(n - 1)
            val frac = srcPos - i0
            val sample = sourcePeaks[i0] * (1f - frac) + sourcePeaks[i1] * frac
            abs(sample).coerceIn(0f, 1f)
        }
    }
}
