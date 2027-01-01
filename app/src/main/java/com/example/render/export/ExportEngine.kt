package com.example.render.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import com.example.engine.GifCodec
import com.example.engine.MediaPipeline
import com.example.engine.ProjectArchiveManager
import com.example.model.AppSettings
import com.example.model.ExportFormat
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GradenProject
import com.example.model.ResolutionPreset
import com.example.model.VideoCodecOption
import com.example.render.RenderMath
import com.example.render.RenderProject
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Renders an export frame by frame: audio through the existing Media3 DSP pipeline, picture
 * through the [Compositor] the preview shares its shaders and layer maths with.
 *
 * The whole job runs on one looper thread. Frames are produced on the export frame grid
 * (`1/fps`), rendered into the encoder's input surface, and muxed together with the audio samples
 * in presentation-time order. Editing the project during a job cannot change the output: the
 * snapshot is frozen before the first frame.
 */
class ExportEngine(private val context: Context) {

    @Volatile private var cancelled = false

    /** Starts the job. The returned lambda cancels it; the output file is deleted on cancel. */
    fun start(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings = MediaPipeline.loadSettings(context),
        playheadMs: Long = 0L,
        onStatus: (ExportStatus) -> Unit
    ): () -> Unit {
        cancelled = false
        com.example.engine.SrtParserAndFontEngine.init(context)

        val stagingDir = File(context.cacheDir, "export_staging").apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "Cweaver_Export" }
        val ext = settings.format.extension
        val outFile = File(stagingDir, "${safeName}_${System.currentTimeMillis() % 10000}.$ext")

        val baseW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.width
        } else {
            settings.effectiveWidth
        }
        val baseH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.height
        } else {
            settings.effectiveHeight
        }
        val (rawW, rawH) = if (settings.autoReframeToReels && baseW >= baseH) {
            val shortSide = baseH.coerceAtLeast(360)
            val portraitH = (shortSide * 16) / 9
            shortSide to portraitH
        } else {
            baseW to baseH
        }
        val outW = (rawW.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)
        val outH = (rawH.coerceAtLeast(16) and 1.inv()).coerceAtLeast(16)
        val fps = if (settings.format == ExportFormat.GIF) {
            settings.fps.coerceIn(5, 20)
        } else {
            settings.fps.coerceIn(1, 120)
        }

        val thread = HandlerThread("render-export", android.os.Process.THREAD_PRIORITY_DISPLAY)
        thread.start()
        Handler(thread.looper).post {
            try {
                when (settings.format) {
                    ExportFormat.GIF -> runGifExport(project, appSettings, outFile, outW, outH, fps, onStatus)
                    ExportFormat.M4A -> runAudioOnlyExport(project, settings, appSettings, outFile, asWav = false, onStatus = onStatus)
                    ExportFormat.WAV -> runAudioOnlyExport(project, settings, appSettings, outFile, asWav = true, onStatus = onStatus)
                    ExportFormat.PNG -> runPngFrameExport(project, appSettings, outFile, outW, outH, playheadMs, onStatus)
                    ExportFormat.CW_ARCHIVE -> runCwArchiveExport(project, appSettings, onStatus)
                    ExportFormat.MP4 -> run(project, settings, appSettings, outFile, outW, outH, fps, onStatus = onStatus)
                    ExportFormat.MOV -> runMovExport(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
                    ExportFormat.THREE_GP -> run3gpExport(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
                    ExportFormat.WEBM -> runWebmExport(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
                    ExportFormat.AVI -> runAviExport(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
                }
            } finally {
                thread.quitSafely()
            }
        }
        return { cancelled = true }
    }

    /**
     * Renders one export frame. In 3D projects this renders the full Z-up world strictly through
     * the timeline's active camera (markers + active-camera keyframes + camera clip keyframes)
     * with `viewport3DCamera = null` so free viewport orbiting can never leak into exports.
     */
    private fun renderFrameForExport(
        comp: Compositor,
        project: GradenProject,
        snapshot: RenderProject,
        tMs: Long,
        ratio: com.example.model.PreviewQualityRatio
    ) {
        if (project.effectiveViewportMode == com.example.model.ViewportMode.MODE_3D) {
            val bmp = runBlocking {
                MediaPipeline.renderCompositeFrame(
                    context = context,
                    project = project,
                    playheadMs = tMs,
                    fastPlaybackMode = false,
                    previewRatio = ratio,
                    viewport3DCamera = null
                )
            }
            try {
                comp.renderBitmapFrame(bmp)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }
        } else {
            comp.render(RenderMath.layers(snapshot, tMs), tMs)
        }
    }

    private fun runCwArchiveExport(
        project: GradenProject,
        appSettings: AppSettings,
        onStatus: (ExportStatus) -> Unit
    ) {
        try {
            onStatus(ExportStatus.Rendering(15, "Packaging project & media into .cwarchive…"))
            val (archiveFile, displayPath, _) = runBlocking {
                ProjectArchiveManager.exportArchive(context, project, appSettings)
            }
            if (cancelled) {
                archiveFile.delete()
                return
            }
            val sizeBytes = archiveFile.takeIf { it.exists() }?.length() ?: 0L
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = project.totalDurationMs
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "CW Archive export failed"))
            }
        }
    }

    private fun runPngFrameExport(
        project: GradenProject,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        playheadMs: Long,
        onStatus: (ExportStatus) -> Unit
    ) {
        var egl: com.example.render.gl.EglCore? = null
        var pbuffer: android.opengl.EGLSurface? = null
        var compositor: Compositor? = null
        try {
            onStatus(ExportStatus.Rendering(15, "Rendering frame ${outW}×${outH}…"))
            val snapshot = RenderProject.freeze(project, project.width, project.height, project.fps)
            val tMs = playheadMs.coerceIn(0L, project.totalDurationMs.coerceAtLeast(0L))
            val core = com.example.render.gl.EglCore()
            egl = core
            val pb = core.createPbufferSurface(outW, outH)
            pbuffer = pb
            core.makeCurrent(pb)
            val comp = Compositor(context, core, project.width, project.height, outW, outH)
            compositor = comp
            renderFrameForExport(comp, project, snapshot, tMs, com.example.model.PreviewQualityRatio.RATIO_1_1)
            val pixels = comp.readOutputArgbPixels()
            if (cancelled) return

            onStatus(ExportStatus.Rendering(75, "Saving PNG image…"))
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            try {
                bmp.setPixels(pixels, 0, outW, 0, 0, outW, outH)
                outFile.outputStream().buffered().use { out ->
                    if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        onStatus(ExportStatus.Failed("Could not encode PNG image."))
                        return
                    }
                }
            } finally {
                bmp.recycle()
            }
            if (!outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("PNG export produced an empty file."))
                return
            }
            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = 0L
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "PNG export failed"))
            }
        } finally {
            runCatching { compositor?.release() }
            pbuffer?.let { s -> egl?.destroySurface(s) }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }

    private fun runAudioOnlyExport(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        asWav: Boolean,
        onStatus: (ExportStatus) -> Unit
    ) {
        val tempM4a = if (asWav) File(context.cacheDir, "export_wav_src_${System.currentTimeMillis()}.m4a") else outFile
        try {
            onStatus(ExportStatus.Rendering(5, "Preparing audio mix…"))
            val composition = MediaPipeline.buildAudioComposition(context, project, settings)
            if (composition == null) {
                onStatus(ExportStatus.Failed("This project has no audio tracks or video audio to export."))
                return
            }
            val ok = ExportAudio.render(context, composition, tempM4a, { progress ->
                val scaled = if (asWav) (5 + progress * 60 / 100) else (5 + progress * 90 / 100)
                onStatus(ExportStatus.Rendering(scaled.coerceIn(5, 95), "Mixing audio…"))
            }, { cancelled })
            if (cancelled) return
            if (!ok || !tempM4a.exists() || tempM4a.length() <= 0L) {
                onStatus(ExportStatus.Failed("Audio render failed."))
                return
            }
            if (asWav) {
                onStatus(ExportStatus.Rendering(72, "Writing lossless WAV…"))
                val decodedOk = decodeAudioFileToWav(tempM4a, outFile)
                if (cancelled) return
                if (!decodedOk || !outFile.exists() || outFile.length() <= 44L) {
                    onStatus(ExportStatus.Failed("Could not convert mixed audio to WAV."))
                    return
                }
            }
            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = project.totalDurationMs
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "Audio export failed"))
            }
        } finally {
            if (asWav) runCatching { tempM4a.delete() }
            if (cancelled) outFile.delete()
        }
    }

    private fun decodeAudioFileToWav(inputFile: File, outputFile: File): Boolean {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(inputFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return false
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return false
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            RandomAccessFile(outputFile, "rw").use { raf ->
                raf.setLength(0L)
                raf.write(ByteArray(44)) // Placeholder for RIFF/WAVE header
                var totalPcmBytes = 0L
                val info = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                while (!sawOutputEos && !cancelled) {
                    if (!sawInputEos) {
                        val inIdx = dec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val buf = dec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                dec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = dec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = dec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = dec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val chunk = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(chunk)
                                raf.write(chunk)
                                totalPcmBytes += chunk.size
                            }
                            dec.releaseOutputBuffer(outIdx, false)
                            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }
                if (cancelled) return false
                raf.seek(0L)
                raf.write(buildWavHeader(totalPcmBytes, sampleRate, channels, 16))
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    companion object {
        internal const val AVI_SAFE_MAX_BYTES = 1_900_000_000L

        internal fun isAviSizeSafe(bytes: Long): Boolean = bytes in 0L..AVI_SAFE_MAX_BYTES

        internal fun estimateAviBytes(frameCount: Long, width: Int, height: Int, bitrateMbps: Int, hasAudio: Boolean, fps: Int): Long {
            val safeFrames = frameCount.coerceAtLeast(1L)
            val safeFps = fps.coerceAtLeast(1)
            val durationSec = safeFrames.toDouble() / safeFps
            val pixels = width.toLong().coerceAtLeast(1L) * height.toLong().coerceAtLeast(1L)
            val jpegQuality = ((bitrateMbps * 2) + 74).coerceIn(76, 95)
            val bpp = 0.06 + ((jpegQuality - 76) / 19.0) * 0.12
            val videoBytes = (pixels * bpp * safeFrames).toLong()
            val audioBytes = if (hasAudio) (durationSec * 44100.0 * 4.0).toLong() else 0L
            return (videoBytes + audioBytes + 1024L).coerceAtLeast(0L)
        }

        internal fun resamplePcm16Chunk(
            input: ByteArray,
            inputSize: Int,
            srcRate: Int,
            dstRate: Int,
            channels: Int
        ): ByteArray {
            val safeChannels = channels.coerceIn(1, 8)
            val blockAlign = safeChannels * 2
            val safeLen = (inputSize.coerceIn(0, input.size) / blockAlign) * blockAlign
            val srcFrames = safeLen / blockAlign
            if (srcFrames <= 0) return ByteArray(0)
            if (srcRate == dstRate || srcFrames == 1) {
                return if (safeLen == input.size) input else input.copyOf(safeLen)
            }
            val dstFrames = ((srcFrames.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
            val inBuf = ByteBuffer.wrap(input, 0, safeLen).order(ByteOrder.LITTLE_ENDIAN)
            val out = ByteArray(dstFrames * blockAlign)
            val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
            val ratio = srcRate.toDouble() / dstRate.toDouble()
            for (i in 0 until dstFrames) {
                val pos = (i * ratio).coerceIn(0.0, (srcFrames - 1).toDouble())
                val idx0 = pos.toInt()
                val idx1 = minOf(idx0 + 1, srcFrames - 1)
                val frac = pos - idx0
                for (ch in 0 until safeChannels) {
                    val s0 = inBuf.getShort((idx0 * safeChannels + ch) * 2).toDouble()
                    val s1 = inBuf.getShort((idx1 * safeChannels + ch) * 2).toDouble()
                    val interp = (s0 + (s1 - s0) * frac).toInt().coerceIn(-32768, 32767)
                    outBuf.putShort((i * safeChannels + ch) * 2, interp.toShort())
                }
            }
            return out
        }

        internal fun buildWavHeader(
            pcmDataBytes: Long,
            sampleRate: Int,
            channels: Int,
            bitsPerSample: Int = 16
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = (channels * (bitsPerSample / 8)).toShort()
            val riffSize = (36L + pcmDataBytes).coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()
            val dataSize = pcmDataBytes.coerceAtMost(UInt.MAX_VALUE.toLong()).toInt()
            val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt(riffSize)
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16) // PCM chunk size
            buf.putShort(1) // PCM format = 1
            buf.putShort(channels.toShort())
            buf.putInt(sampleRate)
            buf.putInt(byteRate)
            buf.putShort(blockAlign)
            buf.putShort(bitsPerSample.toShort())
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(dataSize)
            return buf.array()
        }

        /**
         * Converts a standard MP4/ISO-BMFF file to a QuickTime `.mov` container by replacing the
         * leading `ftyp` atom with major brand `qt  ` and patching any `stco` / `co64` chunk offset
         * tables inside `moov` if the `ftyp` atom length changed.
         */
        internal fun remuxMp4ToMov(mp4File: File, movFile: File): Boolean {
            if (!mp4File.exists() || mp4File.length() < 16L) return false
            val fileLen = mp4File.length()
            RandomAccessFile(mp4File, "r").use { src ->
                val header = ByteArray(8)
                src.readFully(header)
                val firstType = String(header, 4, 4, Charsets.US_ASCII)
                val rawFirstSize = ByteBuffer.wrap(header, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                val firstHeaderSize = if (rawFirstSize == 1L) 16 else 8
                val origFtypSize = if (rawFirstSize == 1L) {
                    val ext = ByteArray(8)
                    src.readFully(ext)
                    ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long
                } else {
                    rawFirstSize
                }
                if (firstType != "ftyp" || origFtypSize < firstHeaderSize || origFtypSize > fileLen) {
                    return false
                }

                // Canonical 20-byte QuickTime ftyp atom: size=20, 'ftyp', 'qt  ', minor=0x200, compat='qt  '
                val qtFtyp = ByteBuffer.allocate(20).order(ByteOrder.BIG_ENDIAN).apply {
                    putInt(20)
                    put("ftyp".toByteArray(Charsets.US_ASCII))
                    put("qt  ".toByteArray(Charsets.US_ASCII))
                    putInt(0x00000200)
                    put("qt  ".toByteArray(Charsets.US_ASCII))
                }.array()
                val delta = qtFtyp.size.toLong() - origFtypSize

                FileOutputStream(movFile).buffered().use { out ->
                    out.write(qtFtyp)
                    var pos = origFtypSize
                    val copyBuf = ByteArray(64 * 1024)
                    while (pos < fileLen) {
                        src.seek(pos)
                        val boxHdr = ByteArray(8)
                        val readHdr = src.read(boxHdr)
                        if (readHdr < 8) break
                        val boxSize32 = ByteBuffer.wrap(boxHdr, 0, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
                        val boxType = String(boxHdr, 4, 4, Charsets.US_ASCII)
                        val (boxSize, hdrLen) = when (boxSize32) {
                            0L -> (fileLen - pos) to 8L
                            1L -> {
                                val ext = ByteArray(8)
                                src.readFully(ext)
                                ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long to 16L
                            }
                            else -> boxSize32 to 8L
                        }
                        if (boxSize < hdrLen || pos + boxSize > fileLen) {
                            // Stream remainder as-is
                            src.seek(pos)
                            var rem = fileLen - pos
                            while (rem > 0) {
                                val chunk = src.read(copyBuf, 0, minOf(copyBuf.size.toLong(), rem).toInt())
                                if (chunk <= 0) break
                                out.write(copyBuf, 0, chunk)
                                rem -= chunk
                            }
                            break
                        }

                        if (boxType == "moov" && delta != 0L && boxSize <= 64L * 1024L * 1024L) {
                            val moovBytes = ByteArray(boxSize.toInt())
                            src.seek(pos)
                            src.readFully(moovBytes)
                            patchChunkOffsetsInContainer(moovBytes, 0, moovBytes.size, delta)
                            out.write(moovBytes)
                        } else {
                            src.seek(pos)
                            var rem = boxSize
                            while (rem > 0) {
                                val chunk = src.read(copyBuf, 0, minOf(copyBuf.size.toLong(), rem).toInt())
                                if (chunk <= 0) break
                                out.write(copyBuf, 0, chunk)
                                rem -= chunk
                            }
                        }
                        pos += boxSize
                    }
                }
            }
            return movFile.exists() && movFile.length() >= 20L
        }

        private fun patchChunkOffsetsInContainer(
            bytes: ByteArray,
            start: Int,
            end: Int,
            delta: Long
        ) {
            if (delta == 0L) return
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            var cursor = start
            // Skip own container box header (8 bytes; extended 16 bytes handled by callers if needed)
            if (cursor == 0 && end >= 8 && String(bytes, 4, 4, Charsets.US_ASCII) == "moov") {
                val sz32 = buf.getInt(0).toLong() and 0xFFFFFFFFL
                cursor = if (sz32 == 1L) 16 else 8
            }
            while (cursor + 8 <= end) {
                val size32 = buf.getInt(cursor).toLong() and 0xFFFFFFFFL
                val type = String(bytes, cursor + 4, 4, Charsets.US_ASCII)
                val hdrSize = if (size32 == 1L) 16 else 8
                val boxSize = when (size32) {
                    0L -> (end - cursor).toLong()
                    1L -> if (cursor + 16 <= end) buf.getLong(cursor + 8) else break
                    else -> size32
                }
                if (boxSize < hdrSize || cursor + boxSize > end) break
                val childStart = cursor + hdrSize
                val childEnd = (cursor + boxSize).toInt()
                when (type) {
                    "trak", "mdia", "minf", "stbl", "edts", "dinf" -> {
                        patchChunkOffsetsInContainer(bytes, childStart, childEnd, delta)
                    }
                    "stco" -> {
                        if (childStart + 8 <= childEnd) {
                            val entryCount = buf.getInt(childStart + 4)
                            var p = childStart + 8
                            for (i in 0 until entryCount) {
                                if (p + 4 > childEnd) break
                                val oldOff = buf.getInt(p).toLong() and 0xFFFFFFFFL
                                buf.putInt(p, (oldOff + delta).coerceAtLeast(0L).toInt())
                                p += 4
                            }
                        }
                    }
                    "co64" -> {
                        if (childStart + 8 <= childEnd) {
                            val entryCount = buf.getInt(childStart + 4)
                            var p = childStart + 8
                            for (i in 0 until entryCount) {
                                if (p + 8 > childEnd) break
                                val oldOff = buf.getLong(p)
                                buf.putLong(p, (oldOff + delta).coerceAtLeast(0L))
                                p += 8
                            }
                        }
                    }
                }
                cursor = childEnd
            }
        }
    }

    private fun runGifExport(
        project: GradenProject,
        appSettings: AppSettings,
        outFile: File,
        requestedW: Int,
        requestedH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        val maxLongEdge = 640
        val longest = maxOf(requestedW, requestedH).coerceAtLeast(1)
        val scale = (maxLongEdge.toFloat() / longest).coerceAtMost(1f)
        val gifW = ((requestedW * scale).toInt().coerceAtLeast(32) and 1.inv()).coerceAtLeast(32)
        val gifH = ((requestedH * scale).toInt().coerceAtLeast(32) and 1.inv()).coerceAtLeast(32)

        val snapshot = RenderProject.freeze(
            project = project,
            width = project.width,
            height = project.height,
            fps = fps
        )
        val frameCount = snapshot.frameCount().coerceIn(1L, 300L)
        val frameDelayMs = (1000L / fps.coerceAtLeast(1)).coerceAtLeast(20L)

        var egl: com.example.render.gl.EglCore? = null
        var pbuffer: android.opengl.EGLSurface? = null
        var compositor: Compositor? = null

        try {
            onStatus(ExportStatus.Rendering(2, "Preparing GIF ${gifW}×${gifH}…"))
            val core = com.example.render.gl.EglCore()
            egl = core
            val pb = core.createPbufferSurface(gifW, gifH)
            pbuffer = pb
            core.makeCurrent(pb)

            val comp = Compositor(context, core, project.width, project.height, gifW, gifH)
            compositor = comp

            val frames = ArrayList<GifCodec.GifFrame>(frameCount.toInt())
            val startNs = System.nanoTime()
            for (n in 0 until frameCount) {
                if (cancelled) return
                val tMs = snapshot.frameTimeMs(n)
                renderFrameForExport(comp, project, snapshot, tMs, com.example.model.PreviewQualityRatio.RATIO_1_4)
                val pixels = comp.readOutputArgbPixels()
                frames += GifCodec.GifFrame(
                    argbPixels = pixels,
                    width = gifW,
                    height = gifH,
                    delayMs = frameDelayMs
                )
                if (n % 4L == 0L || n == frameCount - 1) {
                    val pct = (5 + (n + 1) * 70L / frameCount).toInt().coerceIn(5, 75)
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                    val remaining = frameCount - (n + 1)
                    val etaMs = if (n > 0L && remaining > 0L) {
                        (elapsedMs * remaining) / (n + 1) + 1_500L
                    } else null
                    onStatus(ExportStatus.Rendering(pct, "Capturing frame ${n + 1}/$frameCount", etaMs))
                }
            }

            if (cancelled) return
            onStatus(ExportStatus.Rendering(82, "Encoding animated GIF…"))
            val ok = outFile.outputStream().buffered().use { out ->
                GifCodec.encodeAnimatedGif(frames, out, loopCount = 0, maxColors = 256)
            }
            if (!ok || !outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("GIF encoding produced an empty file."))
                return
            }

            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = frameCount * frameDelayMs
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "GIF export failed"))
            }
        } finally {
            runCatching { compositor?.release() }
            pbuffer?.let { s -> egl?.destroySurface(s) }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }


    private fun runMovExport(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        val tempMp4 = File(context.cacheDir, "export_mov_src_${System.currentTimeMillis()}.mp4")
        try {
            var tempCompleted: ExportStatus.Completed? = null
            var tempFailure: ExportStatus.Failed? = null
            run(
                project = project,
                settings = settings.copy(format = ExportFormat.MP4),
                appSettings = appSettings,
                outFile = tempMp4,
                outW = outW,
                outH = outH,
                fps = fps,
                publishToSystem = false,
                onStatus = { st ->
                    when (st) {
                        is ExportStatus.Rendering -> onStatus(
                            st.copy(progressPercent = (st.progressPercent * 0.94f).toInt().coerceIn(0, 94))
                        )
                        is ExportStatus.Completed -> tempCompleted = st
                        is ExportStatus.Failed -> tempFailure = st
                        ExportStatus.Idle -> Unit
                    }
                }
            )
            if (cancelled) return
            tempFailure?.let {
                onStatus(it)
                return
            }
            if (tempCompleted == null || !tempMp4.exists() || tempMp4.length() <= 0L) {
                onStatus(ExportStatus.Failed("MOV intermediate render failed."))
                return
            }
            onStatus(ExportStatus.Rendering(96, "Packaging QuickTime MOV container…"))
            val remuxed = remuxMp4ToMov(tempMp4, outFile)
            if (!remuxed || !outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("Failed to package MOV container."))
                return
            }
            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = tempCompleted?.durationMs ?: project.totalDurationMs
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "MOV export failed"))
            }
        } finally {
            runCatching { tempMp4.delete() }
            if (cancelled) outFile.delete()
        }
    }

    private fun run3gpExport(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        // 3GPP expects H.264 AVC (not HEVC) + AAC audio
        val forcedSettings = settings.copy(codec = VideoCodecOption.H264)
        run(
            project = project,
            settings = forcedSettings,
            appSettings = appSettings,
            outFile = outFile,
            outW = outW,
            outH = outH,
            fps = fps,
            muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP,
            publishToSystem = true,
            onStatus = onStatus
        )
    }

    private fun run(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        muxerFormat: Int = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
        publishToSystem: Boolean = true,
        onStatus: (ExportStatus) -> Unit
    ) {
        val snapshot = RenderProject.freeze(
            project = project,
            width = project.width,
            height = project.height,
            fps = fps
        )
        val audioFile = File(context.cacheDir, "export_audio_${System.currentTimeMillis()}.m4a")
        var audio: AudioReader? = null
        var encoder: VideoEncoder? = null
        var egl: com.example.render.gl.EglCore? = null
        var compositor: Compositor? = null
        var surface: android.opengl.EGLSurface? = null
        var muxer: MediaMuxer? = null
        var audioTrack = -1
        var videoTrack = -1

        try {
            onStatus(ExportStatus.Rendering(0, "Preparing audio…"))
            val composition = MediaPipeline.buildAudioComposition(context, project, settings)
            if (composition != null) {
                onStatus(ExportStatus.Rendering(1, "Mixing audio…"))
                val ok = ExportAudio.render(context, composition, audioFile, { progress ->
                    onStatus(ExportStatus.Rendering((1 + progress * 9 / 100).coerceIn(1, 10), "Mixing audio…"))
                }, { cancelled })
                if (cancelled) return
                if (!ok) {
                    onStatus(ExportStatus.Failed("Audio render failed. Try exporting without audio tracks."))
                    return
                }
                audio = runCatching { AudioReader(audioFile.absolutePath) }.getOrNull()
            }
            if (cancelled) return

            val mime = if (settings.codec == VideoCodecOption.H265) {
                MediaFormat.MIMETYPE_VIDEO_HEVC
            } else {
                MediaFormat.MIMETYPE_VIDEO_AVC
            }
            val enc = VideoEncoder(
                width = outW,
                height = outH,
                fps = fps,
                bitrate = settings.bitrateMbps.coerceIn(1, 200) * 1_000_000,
                mime = mime
            )
            encoder = enc
            enc.start()

            val core = com.example.render.gl.EglCore()
            egl = core
            val window = core.createWindowSurface(enc.inputSurface!!)
            surface = window
            core.makeCurrent(window)

            val comp = Compositor(context, core, project.width, project.height, outW, outH)
            compositor = comp

            val frameCount = snapshot.frameCount().coerceAtLeast(1L)
            val pending = ArrayDeque<Encoded>()
            fun startMuxer(videoFormat: MediaFormat) {
                if (muxer != null) return
                val m = MediaMuxer(outFile.absolutePath, muxerFormat)
                videoTrack = m.addTrack(videoFormat)
                audioTrack = audio?.let { runCatching { m.addTrack(it.format) }.getOrNull() } ?: -1
                m.start()
                muxer = m
                for (sample in pending) {
                    drainAudio(audio, m, audioTrack, sample.ptsUs)
                    m.writeSampleData(videoTrack, ByteBuffer.wrap(sample.data), sample.info())
                }
                pending.clear()
            }

            fun writeSample(info: MediaCodec.BufferInfo, buffer: ByteBuffer) {
                val data = ByteArray(info.size)
                buffer.get(data)
                if (muxer == null) {
                    pending.addLast(Encoded(data, info.presentationTimeUs, info.flags))
                    return
                }
                val m = muxer ?: return
                drainAudio(audio, m, audioTrack, info.presentationTimeUs)
                m.writeSampleData(
                    videoTrack,
                    ByteBuffer.wrap(data),
                    MediaCodec.BufferInfo().apply {
                        set(0, data.size, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    }
                )
            }

            onStatus(ExportStatus.Rendering(10, "Encoding ${outW}×${outH}…"))
            var smoothedMsPerFrame = 0.0
            for (n in 0 until frameCount) {
                if (cancelled) break
                val frameStartNs = System.nanoTime()
                val tMs = snapshot.frameTimeMs(n)
                val tUs = (n * 1_000_000L) / fps
                renderFrameForExport(comp, project, snapshot, tMs, com.example.model.PreviewQualityRatio.RATIO_1_1)
                core.setPresentationTime(window, tUs * 1000L)
                core.swapBuffers(window)
                enc.drain(0L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }

                val frameMs = (System.nanoTime() - frameStartNs) / 1_000_000.0
                smoothedMsPerFrame = if (smoothedMsPerFrame == 0.0) frameMs
                    else smoothedMsPerFrame * 0.9 + frameMs * 0.1

                if (n % 8L == 0L || n == frameCount - 1) {
                    val pct = (10 + (n + 1) * 88L / frameCount).toInt().coerceIn(10, 98)
                    val remaining = frameCount - (n + 1)
                    val etaMs = if (remaining > 0 && smoothedMsPerFrame > 0.0) {
                        (smoothedMsPerFrame * remaining).toLong() + 2_000L
                    } else null
                    onStatus(ExportStatus.Rendering(pct, "Encoding frame ${n + 1}/$frameCount", etaMs))
                }
            }

            if (cancelled) return

            enc.signalEndOfStream()
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                val finished = enc.drain(10_000L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }
                if (finished) break
            }

            muxer?.let { m ->
                drainAudio(audio, m, audioTrack, Long.MAX_VALUE)
                runCatching { m.stop() }
            }
            muxer = null

            if (!outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("Export produced an empty file."))
                return
            }
            val sizeBytes = outFile.length()
            val displayPath = if (publishToSystem) {
                MediaPipeline.publishExport(context, outFile, appSettings)
            } else {
                outFile.absolutePath
            }
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = frameCount * 1000L / fps
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "Export failed"))
            }
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            audio?.release()
            audioFile.delete()
            runCatching { compositor?.release() }
            surface?.let { s -> egl?.destroySurface(s) }
            runCatching { encoder?.release() }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }

    private fun hasEncoderForMime(mime: String): Boolean = runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        list.codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }.getOrDefault(false)

    private data class StreamingEncodedAudioTrack(
        val format: MediaFormat,
        val packetFile: File
    )

    private fun transcodeM4aForWebm(m4aFile: File): StreamingEncodedAudioTrack? {
        val targetMime = when {
            hasEncoderForMime(MediaFormat.MIMETYPE_AUDIO_OPUS) -> MediaFormat.MIMETYPE_AUDIO_OPUS
            hasEncoderForMime(MediaFormat.MIMETYPE_AUDIO_VORBIS) -> MediaFormat.MIMETYPE_AUDIO_VORBIS
            else -> return null
        }
        val stamp = System.currentTimeMillis()
        val pcmTemp = File(context.cacheDir, "export_webm_pcm_$stamp.pcm")
        val packetTemp = File(context.cacheDir, "export_webm_pkts_$stamp.bin")
        var encoder: MediaCodec? = null
        var succeeded = false
        return try {
            val pcmInfo = decodeAudioFileToPcmFile(m4aFile, pcmTemp) ?: return null
            val (sampleRate, channels) = pcmInfo
            val safeChannels = channels.coerceIn(1, 2)
            val blockAlign = safeChannels * 2
            val targetRate = if (targetMime == MediaFormat.MIMETYPE_AUDIO_OPUS) 48_000 else sampleRate
            val encFormat = MediaFormat.createAudioFormat(targetMime, targetRate, safeChannels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, if (targetMime == MediaFormat.MIMETYPE_AUDIO_OPUS) 128_000 else 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }
            val enc = MediaCodec.createEncoderByType(targetMime)
            encoder = enc
            enc.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            enc.start()

            var negotiatedFormat: MediaFormat? = null
            var packetCount = 0L
            val info = MediaCodec.BufferInfo()
            val maxChunk = 3840 * safeChannels
            val readBuf = ByteArray(((16 * 1024) / blockAlign).coerceAtLeast(1) * blockAlign)
            var pendingChunk = ByteArray(0)
            var pendingOffset = 0
            var fileEof = false
            var inputEos = false
            var outputEos = false
            var totalSamplesFed = 0L

            java.io.DataOutputStream(java.io.BufferedOutputStream(FileOutputStream(packetTemp), 32 * 1024)).use { pktOut ->
                FileInputStream(pcmTemp).buffered(32 * 1024).use { pcmIn ->
                    while (!outputEos && !cancelled) {
                        if (!inputEos) {
                            if (pendingOffset >= pendingChunk.size && !fileEof) {
                                val r = pcmIn.read(readBuf)
                                if (r <= 0) {
                                    fileEof = true
                                } else {
                                    val aligned = (r / blockAlign) * blockAlign
                                    if (aligned > 0) {
                                        pendingChunk = if (targetRate != sampleRate) {
                                            resamplePcm16Chunk(readBuf, aligned, sampleRate, targetRate, safeChannels)
                                        } else {
                                            readBuf.copyOf(aligned)
                                        }
                                        pendingOffset = 0
                                    }
                                }
                            }
                            val inIdx = enc.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val buf = enc.getInputBuffer(inIdx)!!
                                buf.clear()
                                if (fileEof && pendingOffset >= pendingChunk.size) {
                                    enc.queueInputBuffer(
                                        inIdx, 0, 0,
                                        (totalSamplesFed * 1_000_000L) / targetRate,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputEos = true
                                } else if (pendingOffset < pendingChunk.size) {
                                    val rawCount = minOf(maxChunk, minOf(buf.remaining(), pendingChunk.size - pendingOffset))
                                    val count = (rawCount / blockAlign) * blockAlign
                                    if (count > 0) {
                                        buf.put(pendingChunk, pendingOffset, count)
                                        val ptsUs = (totalSamplesFed * 1_000_000L) / targetRate
                                        totalSamplesFed += count / blockAlign
                                        pendingOffset += count
                                        enc.queueInputBuffer(inIdx, 0, count, ptsUs, 0)
                                    } else {
                                        enc.queueInputBuffer(inIdx, 0, 0, (totalSamplesFed * 1_000_000L) / targetRate, 0)
                                        pendingOffset = pendingChunk.size
                                    }
                                } else {
                                    enc.queueInputBuffer(inIdx, 0, 0, (totalSamplesFed * 1_000_000L) / targetRate, 0)
                                }
                            }
                        }

                        var outIdx = enc.dequeueOutputBuffer(info, if (inputEos) 10_000L else 0L)
                        while (outIdx >= 0 || outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                negotiatedFormat = enc.outputFormat
                            } else {
                                val outBuf = enc.getOutputBuffer(outIdx)
                                val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                                if (outBuf != null && info.size > 0 && !isConfig) {
                                    val pkt = ByteArray(info.size)
                                    outBuf.position(info.offset)
                                    outBuf.limit(info.offset + info.size)
                                    outBuf.get(pkt)
                                    pktOut.writeLong(info.presentationTimeUs.coerceAtLeast(0L))
                                    pktOut.writeInt(info.flags)
                                    pktOut.writeInt(pkt.size)
                                    pktOut.write(pkt)
                                    packetCount++
                                }
                                enc.releaseOutputBuffer(outIdx, false)
                                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                    outputEos = true
                                    break
                                }
                            }
                            outIdx = enc.dequeueOutputBuffer(info, 0L)
                        }
                    }
                }
                pktOut.flush()
            }
            val finalFmt = negotiatedFormat ?: return null
            if (packetCount <= 0L || !packetTemp.exists()) return null
            succeeded = true
            StreamingEncodedAudioTrack(finalFmt, packetTemp)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { pcmTemp.delete() }
            if (!succeeded) runCatching { packetTemp.delete() }
        }
    }

    private fun decodeAudioFileToPcmFile(inputFile: File, pcmOutFile: File): Pair<Int, Int>? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(inputFile.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return null
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

            val dec = MediaCodec.createDecoderByType(mime)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()

            FileOutputStream(pcmOutFile).buffered().use { out ->
                val info = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                while (!sawOutputEos && !cancelled) {
                    if (!sawInputEos) {
                        val inIdx = dec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val buf = dec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(buf, 0)
                            if (sampleSize < 0) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                dec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = dec.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = dec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = dec.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val chunk = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.get(chunk)
                                out.write(chunk)
                            }
                            dec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                    }
                }
            }
            if (cancelled) return null
            sampleRate to channels
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun runWebmExport(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        val videoMime = when {
            hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_VP9) -> MediaFormat.MIMETYPE_VIDEO_VP9
            hasEncoderForMime(MediaFormat.MIMETYPE_VIDEO_VP8) -> MediaFormat.MIMETYPE_VIDEO_VP8
            else -> {
                onStatus(ExportStatus.Failed("WebM video encoder (VP8/VP9) is not available on this device."))
                return
            }
        }
        val snapshot = RenderProject.freeze(project, project.width, project.height, fps)
        val audioM4a = File(context.cacheDir, "export_webm_aud_${System.currentTimeMillis()}.m4a")
        var webmAudio: StreamingEncodedAudioTrack? = null
        var webmAudioIn: java.io.DataInputStream? = null
        var nextAudioSample: Encoded? = null
        var audioEof = false
        var encoder: VideoEncoder? = null
        var egl: com.example.render.gl.EglCore? = null
        var compositor: Compositor? = null
        var surface: android.opengl.EGLSurface? = null
        var muxer: MediaMuxer? = null
        var videoTrack = -1
        var audioTrack = -1
        var lastAudioPtsUs = -1L

        fun readNextWebmAudioSample(): Encoded? {
            if (audioEof) return null
            val input = webmAudioIn ?: return null
            return try {
                val pts = input.readLong()
                val flags = input.readInt()
                val size = input.readInt()
                if (size < 0 || size > 4 * 1024 * 1024) {
                    audioEof = true
                    null
                } else {
                    val data = ByteArray(size)
                    input.readFully(data)
                    Encoded(data, pts, flags)
                }
            } catch (_: java.io.EOFException) {
                audioEof = true
                null
            } catch (_: Throwable) {
                audioEof = true
                null
            }
        }

        fun drainWebmAudio(m: MediaMuxer, upToUs: Long) {
            if (webmAudio == null || audioTrack < 0) return
            while (true) {
                val sample = nextAudioSample ?: readNextWebmAudioSample().also { nextAudioSample = it } ?: break
                val clampedPts = maxOf(sample.ptsUs, lastAudioPtsUs + 1L)
                if (clampedPts > upToUs && upToUs != Long.MAX_VALUE) break
                lastAudioPtsUs = clampedPts
                nextAudioSample = null
                m.writeSampleData(
                    audioTrack,
                    ByteBuffer.wrap(sample.data),
                    MediaCodec.BufferInfo().apply {
                        set(0, sample.data.size, clampedPts, sample.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    }
                )
            }
        }

        try {
            onStatus(ExportStatus.Rendering(0, "Preparing audio…"))
            val composition = MediaPipeline.buildAudioComposition(context, project, settings)
            if (composition != null) {
                val ok = ExportAudio.render(context, composition, audioM4a, { progress ->
                    onStatus(ExportStatus.Rendering((1 + progress * 6 / 100).coerceIn(1, 7), "Mixing audio…"))
                }, { cancelled })
                if (cancelled) return
                if (ok && audioM4a.exists()) {
                    onStatus(ExportStatus.Rendering(8, "Encoding WebM audio…"))
                    webmAudio = transcodeM4aForWebm(audioM4a)
                    webmAudio?.let {
                        webmAudioIn = java.io.DataInputStream(java.io.BufferedInputStream(FileInputStream(it.packetFile), 32 * 1024))
                    }
                }
            }
            if (cancelled) return

            val enc = VideoEncoder(
                width = outW,
                height = outH,
                fps = fps,
                bitrate = settings.bitrateMbps.coerceIn(1, 120) * 1_000_000,
                mime = videoMime
            )
            encoder = enc
            enc.start()

            val core = com.example.render.gl.EglCore()
            egl = core
            val window = core.createWindowSurface(enc.inputSurface!!)
            surface = window
            core.makeCurrent(window)

            val comp = Compositor(context, core, project.width, project.height, outW, outH)
            compositor = comp

            val frameCount = snapshot.frameCount().coerceAtLeast(1L)
            val pending = ArrayDeque<Encoded>()

            fun startMuxer(videoFormat: MediaFormat) {
                if (muxer != null) return
                val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
                videoTrack = m.addTrack(videoFormat)
                audioTrack = webmAudio?.let { runCatching { m.addTrack(it.format) }.getOrNull() } ?: -1
                m.start()
                muxer = m
                for (sample in pending) {
                    drainWebmAudio(m, sample.ptsUs)
                    m.writeSampleData(videoTrack, ByteBuffer.wrap(sample.data), sample.info())
                }
                pending.clear()
            }

            fun writeSample(info: MediaCodec.BufferInfo, buffer: ByteBuffer) {
                val data = ByteArray(info.size)
                buffer.get(data)
                if (muxer == null) {
                    pending.addLast(Encoded(data, info.presentationTimeUs, info.flags))
                    return
                }
                val m = muxer ?: return
                drainWebmAudio(m, info.presentationTimeUs)
                m.writeSampleData(
                    videoTrack,
                    ByteBuffer.wrap(data),
                    MediaCodec.BufferInfo().apply {
                        set(0, data.size, info.presentationTimeUs, info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    }
                )
            }

            onStatus(ExportStatus.Rendering(10, "Encoding WebM ${outW}×${outH}…"))
            for (n in 0 until frameCount) {
                if (cancelled) break
                val tMs = snapshot.frameTimeMs(n)
                val tUs = (n * 1_000_000L) / fps
                renderFrameForExport(comp, project, snapshot, tMs, com.example.model.PreviewQualityRatio.RATIO_1_1)
                core.setPresentationTime(window, tUs * 1000L)
                core.swapBuffers(window)
                enc.drain(0L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }
                if (n % 8L == 0L || n == frameCount - 1) {
                    val pct = (10 + (n + 1) * 88L / frameCount).toInt().coerceIn(10, 98)
                    onStatus(ExportStatus.Rendering(pct, "Encoding WebM frame ${n + 1}/$frameCount"))
                }
            }
            if (cancelled) return

            enc.signalEndOfStream()
            val deadline = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < deadline) {
                if (enc.drain(10_000L, ::startMuxer) { info, buffer -> writeSample(info, buffer) }) break
            }
            muxer?.let { m ->
                drainWebmAudio(m, Long.MAX_VALUE)
                runCatching { m.stop() }
            }
            muxer = null

            if (!outFile.exists() || outFile.length() <= 0L) {
                onStatus(ExportStatus.Failed("WebM export produced an empty file."))
                return
            }
            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = frameCount * 1000L / fps
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "WebM export failed"))
            }
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { webmAudioIn?.close() }
            runCatching { webmAudio?.packetFile?.delete() }
            runCatching { audioM4a.delete() }
            runCatching { compositor?.release() }
            surface?.let { s -> egl?.destroySurface(s) }
            runCatching { encoder?.release() }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }

    private fun runAviExport(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        val snapshot = RenderProject.freeze(project, project.width, project.height, fps)
        val frameCount = snapshot.frameCount().coerceAtLeast(1L)
        val audioM4a = File(context.cacheDir, "export_avi_aud_${System.currentTimeMillis()}.m4a")
        val pcmTemp = File(context.cacheDir, "export_avi_pcm_${System.currentTimeMillis()}.pcm")
        var egl: com.example.render.gl.EglCore? = null
        var pbuffer: android.opengl.EGLSurface? = null
        var compositor: Compositor? = null
        var aviMuxer: AviMuxer? = null

        try {
            var audioSampleRate = 44100
            var audioChannels = 2
            var hasPcmAudio = false
            onStatus(ExportStatus.Rendering(2, "Preparing AVI audio…"))
            val composition = MediaPipeline.buildAudioComposition(context, project, settings)
            if (composition != null) {
                val ok = ExportAudio.render(context, composition, audioM4a, { progress ->
                    onStatus(ExportStatus.Rendering((2 + progress * 8 / 100).coerceIn(2, 10), "Mixing AVI audio…"))
                }, { cancelled })
                if (cancelled) return
                if (ok && audioM4a.exists()) {
                    val info = decodeAudioFileToPcmFile(audioM4a, pcmTemp)
                    if (info != null && pcmTemp.exists() && pcmTemp.length() > 0L) {
                        audioSampleRate = info.first
                        audioChannels = info.second
                        hasPcmAudio = true
                    }
                }
            }
            if (cancelled) return

            val estimatedBytes = estimateAviBytes(frameCount, outW, outH, settings.bitrateMbps, hasPcmAudio, fps)
            if (!isAviSizeSafe(estimatedBytes)) {
                onStatus(
                    ExportStatus.Failed(
                        "AVI exceeds the 2 GB 32-bit RIFF limit. Use MP4 or MOV for long or 4K exports."
                    )
                )
                return
            }

            val core = com.example.render.gl.EglCore()
            egl = core
            val pb = core.createPbufferSurface(outW, outH)
            pbuffer = pb
            core.makeCurrent(pb)

            val comp = Compositor(context, core, project.width, project.height, outW, outH)
            compositor = comp

            val mux = AviMuxer(
                outFile = outFile,
                width = outW,
                height = outH,
                fps = fps,
                hasAudio = hasPcmAudio,
                audioSampleRate = audioSampleRate,
                audioChannels = audioChannels
            )
            aviMuxer = mux

            val jpegQuality = ((settings.bitrateMbps * 2) + 74).coerceIn(76, 95)
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val jpegStream = ByteArrayOutputStream(outW * outH / 4)
            val pcmStream = if (hasPcmAudio) FileInputStream(pcmTemp).buffered() else null
            val blockAlign = (audioChannels * 2).coerceAtLeast(2)
            val bytesPerSecond = audioSampleRate * blockAlign
            var pcmAccumulator = 0.0
            val pcmPerFrameExact = bytesPerSecond.toDouble() / fps.coerceAtLeast(1)

            try {
                pcmStream.use { pcmIn ->
                    for (n in 0 until frameCount) {
                        if (cancelled) break
                        if (n % 30L == 0L && !isAviSizeSafe(outFile.length())) {
                            runCatching { aviMuxer?.close() }
                            aviMuxer = null
                            outFile.delete()
                            onStatus(
                                ExportStatus.Failed(
                                    "AVI exceeded the 2 GB 32-bit RIFF limit. Use MP4 or MOV for long or 4K exports."
                                )
                            )
                            return
                        }
                        val tMs = snapshot.frameTimeMs(n)
                        renderFrameForExport(comp, project, snapshot, tMs, com.example.model.PreviewQualityRatio.RATIO_1_2)
                        val pixels = comp.readOutputArgbPixels()
                        bitmap.setPixels(pixels, 0, outW, 0, 0, outW, outH)
                        jpegStream.reset()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, jpegStream)
                        mux.writeVideoFrame(jpegStream.toByteArray())

                        if (pcmIn != null) {
                            pcmAccumulator += pcmPerFrameExact
                            val alignedBytes = ((pcmAccumulator.toInt() / blockAlign) * blockAlign).coerceAtLeast(0)
                            pcmAccumulator -= alignedBytes
                            if (alignedBytes > 0) {
                                val chunk = ByteArray(alignedBytes)
                                val read = readFullyUpTo(pcmIn, chunk)
                                if (read > 0) {
                                    mux.writeAudioPcmChunk(if (read == chunk.size) chunk else chunk.copyOf(read))
                                }
                            }
                        }

                        if (n % 4L == 0L || n == frameCount - 1) {
                            val pct = (12 + (n + 1) * 84L / frameCount).toInt().coerceIn(12, 96)
                            onStatus(ExportStatus.Rendering(pct, "Encoding AVI frame ${n + 1}/$frameCount"))
                        }
                    }

                    if (!cancelled && pcmIn != null) {
                        val tail = ByteArray(64 * 1024)
                        while (true) {
                            val r = pcmIn.read(tail)
                            if (r <= 0) break
                            mux.writeAudioPcmChunk(if (r == tail.size) tail.copyOf() else tail.copyOf(r))
                        }
                    }
                }
            } finally {
                bitmap.recycle()
            }

            if (cancelled) return
            onStatus(ExportStatus.Rendering(98, "Finalizing AVI index…"))
            mux.finish()
            aviMuxer = null

            if (!outFile.exists() || outFile.length() <= 64L) {
                onStatus(ExportStatus.Failed("AVI export produced an empty file."))
                return
            }
            val sizeBytes = outFile.length()
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = sizeBytes,
                    durationMs = frameCount * 1000L / fps
                )
            )
        } catch (t: Throwable) {
            if (!cancelled) {
                onStatus(ExportStatus.Failed(t.message ?: "AVI export failed"))
            }
        } finally {
            runCatching { aviMuxer?.close() }
            runCatching { audioM4a.delete() }
            runCatching { pcmTemp.delete() }
            runCatching { compositor?.release() }
            pbuffer?.let { s -> egl?.destroySurface(s) }
            runCatching { egl?.release() }
            if (cancelled) outFile.delete()
        }
    }

    private fun readFullyUpTo(input: java.io.InputStream, dest: ByteArray): Int {
        var total = 0
        while (total < dest.size) {
            val n = input.read(dest, total, dest.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun drainAudio(
        audio: AudioReader?,
        muxer: MediaMuxer,
        track: Int,
        upToUs: Long
    ) {
        if (audio == null || track < 0) return
        while (audio.hasSample() && audio.pendingUs <= upToUs) {
            audio.writeTo(muxer, track)
        }
    }

    private data class Encoded(val data: ByteArray, val ptsUs: Long, val flags: Int) {
        fun info(): MediaCodec.BufferInfo = MediaCodec.BufferInfo().apply {
            set(0, data.size, ptsUs, flags and MediaCodec.BUFFER_FLAG_KEY_FRAME)
        }
    }
}
