package com.example.engine

import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.inspector.MediaExtractorCompat
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Shared container extractor adapter supporting Android [MediaExtractor] with seamless
 * [MediaExtractorCompat] (Media3 Ogg/Opus/Matroska/MP3/MP4) fallback, plus zero-boxing
 * inline PCM resampling for both short and long audio files (8/16/24/32-bit & float).
 */
internal interface AudioContainerExtractor {
    val trackCount: Int
    fun getTrackFormat(index: Int): MediaFormat
    fun selectTrack(index: Int)
    fun seekTo(timeUs: Long, mode: Int)
    fun readSampleData(byteBuf: ByteBuffer, offset: Int): Int
    val sampleTime: Long
    fun advance(): Boolean
    fun release()
}

internal object AudioDecoderSupport {

    fun openPlatformExtractor(localFile: File?, uri: Uri, context: Context?): AudioContainerExtractor? {
        val ext = MediaExtractor()
        val opened = runCatching {
            if (localFile != null && localFile.exists()) {
                ext.setDataSource(localFile.absolutePath)
                true
            } else if (context != null) {
                ext.setDataSource(context, uri, null)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!opened) {
            runCatching { ext.release() }
            return null
        }
        return object : AudioContainerExtractor {
            override val trackCount: Int get() = ext.trackCount
            override fun getTrackFormat(index: Int): MediaFormat = ext.getTrackFormat(index)
            override fun selectTrack(index: Int) = ext.selectTrack(index)
            override fun seekTo(timeUs: Long, mode: Int) = ext.seekTo(timeUs, mode)
            override fun readSampleData(byteBuf: ByteBuffer, offset: Int): Int = ext.readSampleData(byteBuf, offset)
            override val sampleTime: Long get() = ext.sampleTime
            override fun advance(): Boolean = ext.advance()
            override fun release() {
                runCatching { ext.release() }
            }
        }
    }

    fun openMedia3Extractor(localFile: File?, uri: Uri, context: Context?): AudioContainerExtractor? {
        val ctx = context ?: return null
        val ext = MediaExtractorCompat(ctx)
        val opened = runCatching {
            if (localFile != null && localFile.exists()) {
                ext.setDataSource(localFile.absolutePath)
                true
            } else {
                ext.setDataSource(uri, 0L)
                true
            }
        }.getOrDefault(false)
        if (!opened) {
            runCatching { ext.release() }
            return null
        }
        return object : AudioContainerExtractor {
            override val trackCount: Int get() = ext.trackCount
            override fun getTrackFormat(index: Int): MediaFormat = ext.getTrackFormat(index)
            override fun selectTrack(index: Int) = ext.selectTrack(index)
            override fun seekTo(timeUs: Long, mode: Int) = ext.seekTo(timeUs, mode)
            override fun readSampleData(byteBuf: ByteBuffer, offset: Int): Int = ext.readSampleData(byteBuf, offset)
            override val sampleTime: Long get() = ext.sampleTime
            override fun advance(): Boolean = ext.advance()
            override fun release() {
                runCatching { ext.release() }
            }
        }
    }

    fun selectFirstAudioTrack(extractor: AudioContainerExtractor): Pair<Int, MediaFormat>? {
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) {
                extractor.selectTrack(i)
                return i to f
            }
        }
        return null
    }

    fun probeAudioDurationMs(localFile: File?, uri: Uri, context: Context?): Long? {
        fun tryExtractor(ext: AudioContainerExtractor?): Long? {
            if (ext == null) return null
            return try {
                val (_, fmt) = selectFirstAudioTrack(ext) ?: return null
                if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                    (fmt.getLong(MediaFormat.KEY_DURATION) / 1000L).takeIf { it > 0L }
                } else null
            } catch (_: Throwable) {
                null
            } finally {
                ext.release()
            }
        }
        return tryExtractor(openPlatformExtractor(localFile, uri, context))
            ?: tryExtractor(openMedia3Extractor(localFile, uri, context))
    }

    fun bytesPerSampleForEncoding(pcmEncoding: Int): Int = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_8BIT -> 1
        AudioFormat.ENCODING_PCM_FLOAT -> 4
        22 /* ENCODING_PCM_32BIT */ -> 4
        21 /* ENCODING_PCM_24BIT_PACKED */ -> 3
        else -> 2
    }

    fun readSampleNormalized(buf: ByteBuffer, byteOffset: Int, pcmEncoding: Int): Float = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_8BIT -> (((buf.get(byteOffset).toInt() and 0xFF) - 128) / 128f).coerceIn(-1f, 1f)
        AudioFormat.ENCODING_PCM_FLOAT -> buf.getFloat(byteOffset).let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f }
        22 /* ENCODING_PCM_32BIT */ -> (buf.getInt(byteOffset).toDouble() / 2147483648.0).toFloat().coerceIn(-1f, 1f)
        21 /* ENCODING_PCM_24BIT_PACKED */ -> {
            val b0 = buf.get(byteOffset).toInt() and 0xFF
            val b1 = buf.get(byteOffset + 1).toInt() and 0xFF
            val b2 = buf.get(byteOffset + 2).toInt()
            (((b2 shl 16) or (b1 shl 8) or b0).toDouble() / 8388608.0).toFloat().coerceIn(-1f, 1f)
        }
        else -> (buf.getShort(byteOffset).toFloat() / 32768f).coerceIn(-1f, 1f)
    }

    fun readSamplePcm16(buf: ByteBuffer, byteOffset: Int, pcmEncoding: Int): Short = when (pcmEncoding) {
        AudioFormat.ENCODING_PCM_8BIT -> (((buf.get(byteOffset).toInt() and 0xFF) - 128) shl 8).coerceIn(-32768, 32767).toShort()
        AudioFormat.ENCODING_PCM_FLOAT -> {
            val f = buf.getFloat(byteOffset)
            val safe = if (f.isFinite()) f.coerceIn(-1f, 1f) else 0f
            (safe * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
        22 /* ENCODING_PCM_32BIT */ -> (buf.getInt(byteOffset) shr 16).coerceIn(-32768, 32767).toShort()
        21 /* ENCODING_PCM_24BIT_PACKED */ -> {
            val b1 = buf.get(byteOffset + 1).toInt() and 0xFF
            val b2 = buf.get(byteOffset + 2).toInt()
            ((b2 shl 8) or b1).coerceIn(-32768, 32767).toShort()
        }
        else -> buf.getShort(byteOffset)
    }

    /**
     * Primitive chunked stereo resampler accumulating directly at [targetRate] in fixed 64 KB
     * [ShortArray] slabs. Eliminates ArrayList<Short> boxing OOMs on long music/audio tracks.
     */
    class SlabbedStereoResampler(
        private val targetRate: Int,
        maxTargetSeconds: Int
    ) {
        private val maxTargetFrames = targetRate * maxTargetSeconds
        private val slabs = ArrayList<ShortArray>()
        private val slabFrames = 16384 // 32768 shorts = 64 KB per slab
        private var currentSlab = ShortArray(slabFrames * 2)
        private var currentSlabPos = 0 // in frames
        var totalOutFrames: Int = 0
            private set

        private var srcPhase = 0.0
        private var prevL = 0f
        private var prevR = 0f
        private var hasPrev = false

        val isFull: Boolean get() = totalOutFrames >= maxTargetFrames

        fun pushPcmBuffer(
            buf: ByteBuffer,
            byteOffset: Int,
            byteSize: Int,
            channels: Int,
            srcRate: Int,
            pcmEncoding: Int
        ) {
            if (isFull || byteSize <= 0 || channels <= 0) return
            buf.order(ByteOrder.LITTLE_ENDIAN)
            val sampleBytes = bytesPerSampleForEncoding(pcmEncoding)
            val frameBytes = sampleBytes * channels
            val frames = byteSize / frameBytes
            if (frames <= 0) return

            val stepOutPerIn = targetRate.toDouble() / srcRate.coerceAtLeast(8000).toDouble()
            for (f in 0 until frames) {
                if (isFull) break
                val fOff = byteOffset + f * frameBytes
                val l = readSamplePcm16(buf, fOff, pcmEncoding).toFloat()
                val r = if (channels >= 2) readSamplePcm16(buf, fOff + sampleBytes, pcmEncoding).toFloat() else l

                if (!hasPrev) {
                    prevL = l
                    prevR = r
                    hasPrev = true
                }

                if (srcRate == targetRate) {
                    emitFrame(
                        l.toInt().coerceIn(-32768, 32767).toShort(),
                        r.toInt().coerceIn(-32768, 32767).toShort()
                    )
                } else {
                    val endPhase = srcPhase + stepOutPerIn
                    var outIdx = kotlin.math.ceil(srcPhase - 1e-9).toInt()
                    val stopIdx = kotlin.math.floor(endPhase - 1e-9).toInt()
                    while (outIdx <= stopIdx && !isFull) {
                        val frac = ((outIdx - srcPhase) / stepOutPerIn).toFloat().coerceIn(0f, 1f)
                        val il = (prevL + (l - prevL) * frac).toInt().coerceIn(-32768, 32767).toShort()
                        val ir = (prevR + (r - prevR) * frac).toInt().coerceIn(-32768, 32767).toShort()
                        emitFrame(il, ir)
                        outIdx++
                    }
                    srcPhase = endPhase - kotlin.math.floor(endPhase)
                }
                prevL = l
                prevR = r
            }
        }

        private fun emitFrame(l: Short, r: Short) {
            if (totalOutFrames >= maxTargetFrames) return
            if (currentSlabPos >= slabFrames) {
                slabs.add(currentSlab)
                currentSlab = ShortArray(slabFrames * 2)
                currentSlabPos = 0
            }
            currentSlab[currentSlabPos * 2] = l
            currentSlab[currentSlabPos * 2 + 1] = r
            currentSlabPos++
            totalOutFrames++
        }

        fun buildInterleavedStereo(): ShortArray {
            if (totalOutFrames <= 0) return ShortArray(0)
            val out = ShortArray(totalOutFrames * 2)
            var dst = 0
            for (slab in slabs) {
                val len = minOf(slab.size, out.size - dst)
                if (len <= 0) break
                System.arraycopy(slab, 0, out, dst, len)
                dst += len
            }
            val rem = minOf(currentSlabPos * 2, out.size - dst)
            if (rem > 0) {
                System.arraycopy(currentSlab, 0, out, dst, rem)
            }
            return out
        }
    }

    /**
     * Decodes any PCM RIFF/WAV file (8/16/24/32-bit integer or 32-bit IEEE float) straight into
     * interleaved stereo shorts at [targetRate] using bounded O(1) IO buffers.
     */
    fun decodeWavFileToStereo(file: File, targetRate: Int, maxSeconds: Int): ShortArray? {
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                if (fis.read(header) < 12) return null
                if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return null

                var audioFormatCode = 1
                var channels = 2
                var sampleRate = targetRate
                var bitsPerSample = 16
                var dataBytesRemaining = 0L
                val chunkHeader = ByteArray(8)
                while (fis.read(chunkHeader) == 8) {
                    val id = String(chunkHeader, 0, 4)
                    val size = ByteBuffer.wrap(chunkHeader, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (id == "fmt ") {
                        val fmt = ByteArray(size.toInt().coerceIn(16, 256))
                        if (fis.read(fmt) < 16) return null
                        val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                        audioFormatCode = bb.short.toInt() and 0xFFFF
                        channels = bb.short.toInt().coerceIn(1, 8)
                        sampleRate = bb.int.coerceAtLeast(8000)
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt().coerceIn(8, 32)
                        val extra = size - fmt.size
                        if (extra > 0) fis.skip(extra)
                    } else if (id == "data") {
                        dataBytesRemaining = size
                        break
                    } else {
                        if (size > 0) {
                            val pad = size + (size and 1L)
                            fis.skip(pad)
                        }
                    }
                }
                if (dataBytesRemaining <= 0L) return null
                val pcmEncoding = when {
                    audioFormatCode == 3 && bitsPerSample == 32 -> AudioFormat.ENCODING_PCM_FLOAT
                    bitsPerSample == 8 -> AudioFormat.ENCODING_PCM_8BIT
                    bitsPerSample == 16 -> AudioFormat.ENCODING_PCM_16BIT
                    bitsPerSample == 24 -> 21
                    bitsPerSample == 32 -> 22
                    else -> return null
                }
                val bytesPerSample = bytesPerSampleForEncoding(pcmEncoding)
                val frameBytes = channels * bytesPerSample
                val resampler = SlabbedStereoResampler(targetRate, maxSeconds)
                val ioBuf = ByteArray(((32 * 1024) / frameBytes).coerceAtLeast(1) * frameBytes)
                val bb = ByteBuffer.wrap(ioBuf).order(ByteOrder.LITTLE_ENDIAN)
                var leftover = 0
                var bytesLeft = dataBytesRemaining

                while (bytesLeft > 0L && !resampler.isFull) {
                    val toRead = minOf((ioBuf.size - leftover).toLong(), bytesLeft).toInt()
                    if (toRead <= 0) break
                    val read = fis.read(ioBuf, leftover, toRead)
                    if (read <= 0) break
                    bytesLeft -= read
                    val total = leftover + read
                    val usable = (total / frameBytes) * frameBytes
                    if (usable > 0) {
                        resampler.pushPcmBuffer(bb, 0, usable, channels, sampleRate, pcmEncoding)
                    }
                    leftover = total - usable
                    if (leftover > 0) {
                        System.arraycopy(ioBuf, usable, ioBuf, 0, leftover)
                    }
                }
                val result = resampler.buildInterleavedStereo()
                if (result.isEmpty()) null else result
            }
        }.getOrNull()
    }
}
