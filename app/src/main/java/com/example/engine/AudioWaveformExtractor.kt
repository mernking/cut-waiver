package com.example.engine

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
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
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Streaming, O(1)-memory PCM waveform extractor.
 * - Fast-path RIFF/WAV parser for instant zero-codec extraction on PCM WAV files.
 * - Streaming MediaExtractor + MediaCodec decoder for MP3, AAC, M4A, MP4, MOV, etc.
 * - Computes normalized RMS/peak buckets and caches results per source path.
 */
object AudioWaveformExtractor {

    private val peakCache = ConcurrentHashMap<String, List<Float>>()

    fun getCached(uriString: String): List<Float>? {
        val path = Uri.parse(uriString).path ?: return null
        return peakCache[path]
    }

    suspend fun extractPeaks(
        uriString: String,
        durationMsHint: Long = 5000L,
        bucketsPerSec: Int = 28
    ): List<Float> = withContext(Dispatchers.IO) {
        if (uriString.isBlank()) return@withContext emptyList()
        val path = Uri.parse(uriString).path ?: return@withContext emptyList()
        peakCache[path]?.let { return@withContext it }

        val file = File(path)
        if (!file.exists() || file.length() <= 44L) return@withContext emptyList()

        val targetBuckets = ((durationMsHint.coerceAtLeast(500L) / 1000.0) * bucketsPerSec)
            .roundToInt()
            .coerceIn(48, 420)

        val peaks = if (file.extension.equals("wav", ignoreCase = true)) {
            extractFromWavFile(file, targetBuckets)
        } else {
            extractWithMediaCodec(file, durationMsHint, targetBuckets)
        }

        if (peaks.isNotEmpty()) {
            peakCache[path] = peaks
        }
        peaks
    }

    /**
     * Direct RIFF/WAV PCM parser: reads chunks sequentially in constant memory (~1-2ms).
     */
    fun extractFromWavFile(file: File, targetBuckets: Int = 140): List<Float> {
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

                if (dataBytesRemaining <= 0L || bitsPerSample != 16) return emptyList()
                val frameBytes = channels * 2
                val totalFrames = (dataBytesRemaining / frameBytes).coerceAtLeast(1L)
                val bucketCount = targetBuckets.coerceIn(24, 480)
                val sumSq = DoubleArray(bucketCount)
                val counts = IntArray(bucketCount)

                val buffer = ByteArray(16 * 1024)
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
                        var monoSum = 0.0
                        for (ch in 0 until channels) {
                            val idx = pos + ch * 2
                            val lo = buffer[idx].toInt() and 0xFF
                            val hi = buffer[idx + 1].toInt()
                            val sample = ((hi shl 8) or lo).toShort().toDouble() / 32768.0
                            monoSum += sample
                        }
                        val mono = monoSum / channels
                        val bucket = ((frameCursor * bucketCount) / totalFrames)
                            .toInt()
                            .coerceIn(0, bucketCount - 1)
                        sumSq[bucket] += mono * mono
                        counts[bucket]++
                        frameCursor++
                        pos += frameBytes
                    }
                }

                normalizeRmsBuckets(sumSq, counts)
            }
        }.getOrElse { emptyList() }
    }

    private fun extractWithMediaCodec(
        file: File,
        durationMsHint: Long,
        targetBuckets: Int
    ): List<Float> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return emptyList()

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(500_000L)
            } else {
                durationMsHint.coerceAtLeast(500L) * 1000L
            }

            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val bucketCount = targetBuckets.coerceIn(24, 480)
            val sumSq = DoubleArray(bucketCount)
            val counts = IntArray(bucketCount)
            val info = MediaCodec.BufferInfo()
            var isInputDone = false
            var isOutputDone = false

            while (!isOutputDone) {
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
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    }
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val bucket = ((info.presentationTimeUs.coerceAtLeast(0L) * bucketCount) / durationUs)
                            .toInt()
                            .coerceIn(0, bucketCount - 1)
                        accumulatePcmBuffer(outBuf, info.size, channelCount, pcmEncoding, bucket, sumSq, counts)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        isOutputDone = true
                    }
                }
            }
            normalizeRmsBuckets(sumSq, counts)
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun accumulatePcmBuffer(
        buf: ByteBuffer,
        size: Int,
        channels: Int,
        pcmEncoding: Int,
        bucket: Int,
        sumSq: DoubleArray,
        counts: IntArray
    ) {
        buf.order(ByteOrder.LITTLE_ENDIAN)
        if (pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT) {
            val floats = size / 4
            val step = max(1, channels * 2)
            var i = 0
            while (i + channels <= floats) {
                val sample = buf.getFloat(buf.position() + i * 4).toDouble().coerceIn(-1.0, 1.0)
                sumSq[bucket] += sample * sample
                counts[bucket]++
                i += step
            }
        } else {
            val shorts = size / 2
            val step = max(1, channels * 2)
            var i = 0
            while (i + channels <= shorts) {
                val s = buf.getShort(buf.position() + i * 2).toDouble() / 32768.0
                sumSq[bucket] += s * s
                counts[bucket]++
                i += step
            }
        }
    }

    private fun normalizeRmsBuckets(sumSq: DoubleArray, counts: IntArray): List<Float> {
        val raw = FloatArray(sumSq.size)
        var maxRms = 0.0001f
        for (i in sumSq.indices) {
            val rms = if (counts[i] > 0) sqrt(sumSq[i] / counts[i]).toFloat() else 0f
            raw[i] = rms
            if (rms > maxRms) maxRms = rms
        }
        return raw.map { v ->
            val norm = (v / maxRms).coerceIn(0f, 1f)
            // Gentle perceptual curve so soft passages remain clearly legible
            sqrt(norm.toDouble()).toFloat().coerceIn(0.06f, 1f)
        }
    }

    /**
     * Slices a clip's source waveform according to [trimStartMs], [durationMs], [speed], and [sourceDurationMs]
     * so trimmed/split audio clips render the exact visual section of their audio wave.
     */
    fun sliceWaveformForClip(
        sourcePeaks: List<Float>,
        trimStartMs: Long,
        clipDurationMs: Long,
        speed: Float,
        sourceDurationMs: Long,
        targetBars: Int
    ): List<Float> {
        if (targetBars <= 0) return emptyList()
        if (sourcePeaks.isEmpty()) {
            return emptyList()
        }
        val safeSourceDur = sourceDurationMs.coerceAtLeast(1L).toFloat()
        val startFrac = (trimStartMs.toFloat() / safeSourceDur).coerceIn(0f, 0.98f)
        val spanSourceMs = (clipDurationMs.toFloat() * speed.coerceIn(0.25f, 3f)).coerceAtLeast(50f)
        val endFrac = ((trimStartMs + spanSourceMs) / safeSourceDur).coerceIn(startFrac + 0.01f, 1f)

        val n = sourcePeaks.size
        val startIdx = startFrac * (n - 1)
        val endIdx = endFrac * (n - 1)
        val spanIdx = (endIdx - startIdx).coerceAtLeast(1f)

        return List(targetBars) { bar ->
            val t = if (targetBars == 1) 0f else bar.toFloat() / (targetBars - 1)
            val srcPos = (startIdx + t * spanIdx).coerceIn(0f, (n - 1).toFloat())
            val i0 = srcPos.toInt()
            val i1 = (i0 + 1).coerceAtMost(n - 1)
            val frac = srcPos - i0
            val sample = sourcePeaks[i0] * (1f - frac) + sourcePeaks[i1] * frac
            abs(sample).coerceIn(0.06f, 1f)
        }
    }
}
