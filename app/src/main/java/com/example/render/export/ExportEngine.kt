package com.example.render.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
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
import java.io.File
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
        if (settings.format == ExportFormat.MOV) {
            onStatus(
                ExportStatus.Failed(
                    "MOV export is not available yet. Choose MP4, GIF, M4A, WAV, PNG, or CW Archive."
                )
            )
            return {}
        }

        val outDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir,
            "Cweaver"
        ).apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "Cweaver_Export" }
        val ext = settings.format.extension
        val outFile = File(outDir, "${safeName}_${System.currentTimeMillis() % 10000}.$ext")

        val rawW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.width
        } else {
            settings.effectiveWidth
        }
        val rawH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) {
            project.height
        } else {
            settings.effectiveHeight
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
                    ExportFormat.MP4, ExportFormat.MOV -> run(project, settings, appSettings, outFile, outW, outH, fps, onStatus)
                }
            } finally {
                thread.quitSafely()
            }
        }
        return { cancelled = true }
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
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = archiveFile.length(),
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
            comp.render(RenderMath.layers(snapshot, tMs), tMs)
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
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = outFile.length(),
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
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = outFile.length(),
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
                comp.render(RenderMath.layers(snapshot, tMs), tMs)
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

            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = outFile.length(),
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

    private fun run(
        project: GradenProject,
        settings: ExportSettings,
        appSettings: AppSettings,
        outFile: File,
        outW: Int,
        outH: Int,
        fps: Int,
        onStatus: (ExportStatus) -> Unit
    ) {
        // Freeze before anything heavy so the output is a snapshot of the project as it was.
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
                val m = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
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
            // ETA from measured throughput: frames done vs wall time, exponentially smoothed so
            // a slow opening (decoder warm-up, first keyframe) does not inflate the estimate.
            val encodeStartNs = System.nanoTime()
            var smoothedMsPerFrame = 0.0
            for (n in 0 until frameCount) {
                if (cancelled) break
                val frameStartNs = System.nanoTime()
                val tMs = snapshot.frameTimeMs(n)
                val tUs = (n * 1_000_000L) / fps
                comp.render(RenderMath.layers(snapshot, tMs), tMs)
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
                        // ~2 s of final drain/mux time is not covered by the per-frame rate.
                        (smoothedMsPerFrame * remaining).toLong() + 2_000L
                    } else null
                    onStatus(
                        ExportStatus.Rendering(
                            pct,
                            "Encoding frame ${n + 1}/$frameCount",
                            etaMs
                        )
                    )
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
            val displayPath = MediaPipeline.publishExport(context, outFile, appSettings)
            onStatus(
                ExportStatus.Completed(
                    outputPath = displayPath,
                    fileSizeBytes = outFile.length(),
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
