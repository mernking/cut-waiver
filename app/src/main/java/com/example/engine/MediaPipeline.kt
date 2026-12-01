package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.core.graphics.withSave
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.model.ClipTransform
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.ExportSettings
import com.example.model.ExportStatus
import com.example.model.GradenProject
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.ResolutionPreset
import com.example.model.TimelineClip
import com.example.model.TimelineTrack
import com.example.model.TrackCategory
import com.example.model.VideoCodecOption
import com.example.model.WheelGrade
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

object MediaPipeline {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Low-priority dedicated dispatcher for video frame decoding & pre-fetching so
     * visual rendering NEVER starves the URGENT_AUDIO master clock thread.
     */
    val videoRenderDispatcher: CoroutineDispatcher = Executors.newFixedThreadPool(2) { r ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            r.run()
        }, "CutWaiver-VideoRender")
    }.asCoroutineDispatcher()

    private val frameCache = object : LruCache<String, Bitmap>(128) {
        override fun entryRemoved(evicted: Boolean, key: String?, oldValue: Bitmap?, newValue: Bitmap?) = Unit
    }

    private val retrieverPool = ConcurrentHashMap<String, MediaMetadataRetriever>()

    private fun getRetriever(path: String): MediaMetadataRetriever? {
        return retrieverPool[path] ?: runCatching {
            MediaMetadataRetriever().apply { setDataSource(path) }
        }.getOrNull()?.also { retriever ->
            retrieverPool.putIfAbsent(path, retriever)?.let { existing ->
                runCatching { retriever.release() }
                return existing
            }
        }
    }

    private fun projectsDir(context: Context): File =
        File(context.filesDir, "graden_projects").apply { mkdirs() }

    private fun thumbsDir(context: Context): File =
        File(context.filesDir, "graden_thumbs").apply { mkdirs() }

    private fun mediaDir(context: Context): File =
        File(context.filesDir, "graden_media").apply { mkdirs() }

    private fun proxyDir(context: Context): File =
        File(context.filesDir, "graden_proxies").apply { mkdirs() }

    fun serializeProjectJson(project: GradenProject): String =
        json.encodeToString(project)

    fun deserializeProjectJson(rawJson: String): GradenProject? =
        runCatching { json.decodeFromString<GradenProject>(rawJson) }.getOrNull()

    fun saveProject(context: Context, project: GradenProject): File {
        val file = File(projectsDir(context), "${project.id}.graden")
        file.writeText(serializeProjectJson(project))
        return file
    }

    fun loadAllProjects(context: Context): List<GradenProject> {
        return projectsDir(context)
            .listFiles { f -> f.extension == "graden" }
            ?.mapNotNull { file -> deserializeProjectJson(file.readText()) }
            ?.sortedByDescending { it.updatedAtMs }
            ?: emptyList()
    }

    suspend fun importProjectFromUri(context: Context, uri: Uri): GradenProject? = withContext(Dispatchers.IO) {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull() ?: return@withContext null
        val decoded = deserializeProjectJson(raw) ?: return@withContext null
        val existingIds = loadAllProjects(context).map { it.id }.toSet()
        val imported = decoded.copy(
            id = if (decoded.id in existingIds) UUID.randomUUID().toString() else decoded.id,
            updatedAtMs = System.currentTimeMillis()
        )
        saveProject(context, imported)
        imported
    }

    fun deleteProject(context: Context, projectId: String) {
        File(projectsDir(context), "$projectId.graden").delete()
    }

    fun detectHardwareEncoderName(isHevc: Boolean): Pair<Boolean, String> {
        val mime = if (isHevc) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val encoders = list.codecInfos.filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }
            val hw = encoders.firstOrNull {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) it.isHardwareAccelerated
                else !it.name.contains("google", ignoreCase = true)
            }
            if (hw != null) {
                val brand = when {
                    hw.name.contains("qcom", true) || hw.name.contains("qti", true) -> "Qualcomm"
                    hw.name.contains("exynos", true) || hw.name.contains("sec", true) -> "Exynos"
                    hw.name.contains("mtk", true) -> "MediaTek"
                    hw.name.contains("c2.android", true) -> "Android"
                    else -> hw.name.substringAfter('.').replaceFirstChar { it.uppercase() }
                }
                true to brand
            } else {
                val sw = encoders.firstOrNull()
                false to (sw?.name?.substringAfter('.') ?: "Software")
            }
        } catch (_: Throwable) {
            false to "Android Codec"
        }
    }

    suspend fun importMediaUri(
        context: Context,
        uri: Uri,
        forcedType: MediaType? = null
    ): MediaAsset? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: ""
        val type = forcedType ?: when {
            mime.startsWith("video") -> MediaType.VIDEO
            mime.startsWith("audio") -> MediaType.AUDIO
            else -> MediaType.IMAGE
        }

        val displayName = queryDisplayName(context, uri)
            ?: when (type) {
                MediaType.VIDEO -> "clip_${System.currentTimeMillis() % 10000}.mp4"
                MediaType.AUDIO -> "audio_${System.currentTimeMillis() % 10000}.m4a"
                MediaType.IMAGE -> "still_${System.currentTimeMillis() % 10000}.jpg"
                MediaType.GRAPHICS -> "graphic_${System.currentTimeMillis() % 10000}.png"
                MediaType.TEXT -> "Title"
                MediaType.CAPTION -> "Caption"
            }

        val ext = displayName.substringAfterLast('.', when (type) {
            MediaType.VIDEO -> "mp4"
            MediaType.AUDIO -> "m4a"
            MediaType.GRAPHICS -> "png"
            else -> "jpg"
        })
        val assetId = UUID.randomUUID().toString()
        val destFile = File(mediaDir(context), "$assetId.$ext")

        runCatching {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }
        }.onFailure { return@withContext null }

        var durationMs = 5000L
        var width = 1920
        var height = 1080
        var hasAudio = false
        var thumbPath: String? = null
        var proxyPath: String? = null

        if (type == MediaType.VIDEO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(500L) ?: 5000L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 1920
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 1080
                hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    ?.equals("yes", ignoreCase = true) == true
                val bmp = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bmp != null) {
                    val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
                    saveScaledJpeg(bmp, thumbFile, 200)
                    thumbPath = thumbFile.absolutePath
                    val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
                    saveScaledJpeg(bmp, proxyFile, 420)
                    proxyPath = proxyFile.absolutePath
                    bmp.recycle()
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
        } else if (type == MediaType.AUDIO) {
            hasAudio = true
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.coerceAtLeast(1000L) ?: 15000L
            } catch (_: Throwable) {
            } finally {
                runCatching { retriever.release() }
            }
        } else if (type == MediaType.IMAGE || type == MediaType.GRAPHICS) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(destFile.absolutePath, opts)
            if (opts.outWidth > 0) width = opts.outWidth
            if (opts.outHeight > 0) height = opts.outHeight
            val bmp = decodeScaledBitmap(destFile.absolutePath, 420, 420)
            if (bmp != null) {
                val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
                saveScaledJpeg(bmp, thumbFile, 200)
                thumbPath = thumbFile.absolutePath
                val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
                saveScaledJpeg(bmp, proxyFile, 420)
                proxyPath = proxyFile.absolutePath
                bmp.recycle()
            }
        }

        val localUriStr = Uri.fromFile(destFile).toString()
        val waveformPeaks = if (hasAudio) {
            AudioWaveformExtractor.extractPeaks(localUriStr, durationMs)
        } else {
            emptyList()
        }

        MediaAsset(
            id = assetId,
            name = displayName,
            uriString = localUriStr,
            type = type,
            durationMs = durationMs,
            width = width,
            height = height,
            hasAudio = hasAudio,
            thumbnailPath = thumbPath,
            proxyPath = proxyPath,
            waveformPeaks = waveformPeaks
        )
    }

    suspend fun extractClipFilmstrip(
        context: Context,
        clip: TimelineClip,
        frameCount: Int = 5
    ): List<String> = withContext(Dispatchers.IO) {
        if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION || clip.type == MediaType.AUDIO) {
            return@withContext emptyList()
        }
        val filePath = Uri.parse(clip.uriString).path ?: return@withContext emptyList()
        if (!File(filePath).exists()) return@withContext emptyList()

        val result = mutableListOf<String>()
        if (clip.type == MediaType.IMAGE || clip.type == MediaType.GRAPHICS) {
            val thumbFile = File(thumbsDir(context), "${clip.id}_0.jpg")
            if (!thumbFile.exists()) {
                decodeScaledBitmap(filePath, 200, 140)?.let { bmp ->
                    saveScaledJpeg(bmp, thumbFile, 160)
                    bmp.recycle()
                }
            }
            if (thumbFile.exists()) result.add(thumbFile.absolutePath)
            return@withContext result
        }

        val retriever = getRetriever(filePath) ?: return@withContext emptyList()
        val safeDuration = clip.sourceDurationMs.coerceAtLeast(500L)
        for (i in 0 until frameCount) {
            val outFile = File(thumbsDir(context), "${clip.id}_$i.jpg")
            if (outFile.exists()) {
                result.add(outFile.absolutePath)
                continue
            }
            val timeUs = ((clip.trimStartMs + (i * safeDuration) / frameCount.coerceAtLeast(1)) * 1000L)
            val frame = runCatching {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }.getOrNull()
            if (frame != null) {
                saveScaledJpeg(frame, outFile, 160)
                frame.recycle()
                result.add(outFile.absolutePath)
            }
        }
        result
    }

    /**
     * Fast composite preview renderer running on low-priority [videoRenderDispatcher]:
     * - Adaptive playback resolution (360px proxy / 560px native during playback; 480px / 760px paused)
     * - Native hardware frame downscaling via getScaledFrameAtTime (API 27+)
     * - Applies color grade + keyframed Transform + active ClipEffects
     */
    suspend fun renderCompositeFrame(
        context: Context,
        project: GradenProject,
        playheadMs: Long,
        bypassGradeForClipId: String? = null,
        fastPlaybackMode: Boolean = false
    ): Bitmap = withContext(videoRenderDispatcher) {
        val targetLongEdge = when {
            fastPlaybackMode && project.proxyEnabled -> 360
            fastPlaybackMode -> 560
            project.proxyEnabled -> 480
            else -> 760
        }
        val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
        val (outW, outH) = if (aspect >= 1f) {
            targetLongEdge to (targetLongEdge / aspect).toInt().coerceAtLeast(120)
        } else {
            (targetLongEdge * aspect).toInt().coerceAtLeast(120) to targetLongEdge
        }

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.rgb(12, 12, 14))

        val trackOrder = project.tracks
            .filter { !it.isAudio && it.isVisible }
            .reversed()

        for (track in trackOrder) {
            val trackClipsSorted = project.clips
                .filter { it.trackId == track.id }
                .sortedBy { it.startTimeMs }
            val activeClips = trackClipsSorted.filter {
                playheadMs >= it.startTimeMs && playheadMs < it.endTimeMs
            }
            for (clip in activeClips) {
                val evaluatedTransform = evaluateEffectsAndTransform(clip, playheadMs)
                if (evaluatedTransform.opacity <= 0.01f) continue

                val trProgress = GLTransitionEngine.evaluateProgress(clip, playheadMs)
                val activeTransition = clip.transitionIn
                if (trProgress != null && activeTransition != null) {
                    val toCanvasBmp = renderSingleClipToCanvas(
                        clip = clip,
                        playheadMs = playheadMs,
                        outW = outW,
                        outH = outH,
                        proxyEnabled = project.proxyEnabled,
                        bypassGradeForClipId = bypassGradeForClipId,
                        fastPlaybackMode = fastPlaybackMode
                    ) ?: continue

                    val prevClip = trackClipsSorted.lastOrNull { it.endTimeMs <= clip.startTimeMs }
                    val fromCanvasBmp = if (prevClip != null) {
                        val tailMs = (prevClip.endTimeMs - 33L).coerceAtLeast(prevClip.startTimeMs)
                        renderSingleClipToCanvas(
                            clip = prevClip,
                            playheadMs = tailMs,
                            outW = outW,
                            outH = outH,
                            proxyEnabled = project.proxyEnabled,
                            bypassGradeForClipId = bypassGradeForClipId,
                            fastPlaybackMode = fastPlaybackMode
                        )
                    } else null

                    val blended = GLTransitionEngine.blendFrames(
                        fromBmp = fromCanvasBmp,
                        toBmp = toCanvasBmp,
                        transition = activeTransition,
                        progress = trProgress
                    )
                    canvas.drawBitmap(blended, 0f, 0f, null)
                    blended.recycle()
                    toCanvasBmp.recycle()
                    fromCanvasBmp?.recycle()
                } else {
                    drawClipOntoCanvas(
                        canvas = canvas,
                        clip = clip,
                        playheadMs = playheadMs,
                        outW = outW,
                        outH = outH,
                        proxyEnabled = project.proxyEnabled,
                        bypassGradeForClipId = bypassGradeForClipId,
                        fastPlaybackMode = fastPlaybackMode
                    )
                }
            }
        }
        output
    }

    private fun evaluateEffectsAndTransform(clip: TimelineClip, playheadMs: Long): ClipTransform {
        val clipLocalTimelineMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        var evaluatedTransform = TransformMath.evaluateAt(clip, playheadMs)
        var zoomDriftAmt = 0f
        for (effect in clip.effects) {
            if (effect.type == EffectType.ZOOM_DRIFT) {
                zoomDriftAmt = maxOf(zoomDriftAmt, TransformMath.evaluateEffectIntensity(effect, clipLocalTimelineMs))
            }
        }
        if (zoomDriftAmt > 0f) {
            evaluatedTransform = evaluatedTransform.copy(
                scale = (evaluatedTransform.scale * (1f + zoomDriftAmt * 0.35f)).coerceIn(0.15f, 4.5f)
            )
        }
        return evaluatedTransform
    }

    private fun renderSingleClipToCanvas(
        clip: TimelineClip,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        proxyEnabled: Boolean,
        bypassGradeForClipId: String?,
        fastPlaybackMode: Boolean
    ): Bitmap? {
        val temp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(temp)
        val drew = drawClipOntoCanvas(c, clip, playheadMs, outW, outH, proxyEnabled, bypassGradeForClipId, fastPlaybackMode)
        return if (drew) temp else {
            temp.recycle()
            null
        }
    }

    private fun drawClipOntoCanvas(
        canvas: Canvas,
        clip: TimelineClip,
        playheadMs: Long,
        outW: Int,
        outH: Int,
        proxyEnabled: Boolean,
        bypassGradeForClipId: String?,
        fastPlaybackMode: Boolean
    ): Boolean {
        val clipLocalTimelineMs = (playheadMs - clip.startTimeMs).coerceIn(0L, clip.durationMs)
        val sourceLocalMs = ((clipLocalTimelineMs * clip.speed).toLong() + clip.trimStartMs)
            .coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(1L))
        val evaluatedTransform = evaluateEffectsAndTransform(clip, playheadMs)
        if (evaluatedTransform.opacity <= 0.01f) return false

        var blurAmt = 0f
        var dofAmt = 0f
        var glowAmt = 0f
        var vignetteAmt = 0f
        var grainAmt = 0f
        var chromaticAmt = 0f
        var sharpenAmt = 0f
        for (effect in clip.effects) {
            val amt = TransformMath.evaluateEffectIntensity(effect, clipLocalTimelineMs)
            if (amt <= 0.005f) continue
            when (effect.type) {
                EffectType.DRIFT_BLUR -> blurAmt = maxOf(blurAmt, amt)
                EffectType.CINEMA_DOF -> dofAmt = maxOf(dofAmt, amt)
                EffectType.GLOW -> glowAmt = maxOf(glowAmt, amt)
                EffectType.VIGNETTE -> vignetteAmt = maxOf(vignetteAmt, amt)
                EffectType.FILM_GRAIN -> grainAmt = maxOf(grainAmt, amt)
                EffectType.CHROMATIC -> chromaticAmt = maxOf(chromaticAmt, amt)
                EffectType.SHARPEN -> sharpenAmt = maxOf(sharpenAmt, amt)
                else -> Unit
            }
        }

        var baseBmp = loadClipFrameCached(clip, sourceLocalMs, outW, outH, proxyEnabled) ?: return false
        var tempEffectBmp: Bitmap? = null
        if (blurAmt > 0.04f) {
            tempEffectBmp = applyFastBlur(baseBmp, blurAmt)
            baseBmp = tempEffectBmp
        } else if (dofAmt > 0.04f) {
            tempEffectBmp = applyCinemaDof(baseBmp, dofAmt)
            baseBmp = tempEffectBmp
        }

        val colorFilter = when {
            clip.id != bypassGradeForClipId && !clip.colorGrade.isNeutral && fastPlaybackMode ->
                ColorMatrixColorFilter(ColorMath.buildColorMatrix(clip.colorGrade))
            glowAmt > 0.05f || grainAmt > 0.05f || sharpenAmt > 0.05f -> {
                val cm = ColorMatrix()
                if (glowAmt > 0.05f) {
                    val boost = 1f + glowAmt * 0.28f
                    cm.postConcat(ColorMatrix(floatArrayOf(
                        boost, 0f, 0f, 0f, glowAmt * 22f,
                        0f, boost, 0f, 0f, glowAmt * 14f,
                        0f, 0f, 1f + glowAmt * 0.1f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                val contrastBoost = grainAmt * 0.18f + sharpenAmt * 0.26f
                if (contrastBoost > 0.02f) {
                    val c = 1f + contrastBoost
                    val t = (1f - c) * 128f
                    cm.postConcat(ColorMatrix(floatArrayOf(
                        c, 0f, 0f, 0f, t,
                        0f, c, 0f, 0f, t,
                        0f, 0f, c, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )))
                }
                ColorMatrixColorFilter(cm)
            }
            else -> null
        }

        if (!fastPlaybackMode && clip.id != bypassGradeForClipId && !clip.colorGrade.isNeutral) {
            val graded = ColorMath.applyPrecisionGrade(baseBmp, clip.colorGrade)
            drawTransformedClip(canvas, graded, evaluatedTransform, outW, outH, colorFilter, chromaticAmt, vignetteAmt)
            if (graded !== baseBmp) graded.recycle()
        } else {
            drawTransformedClip(canvas, baseBmp, evaluatedTransform, outW, outH, colorFilter, chromaticAmt, vignetteAmt)
        }
        tempEffectBmp?.recycle()
        return true
    }

    private fun applyCinemaDof(src: Bitmap, intensity: Float): Bitmap {
        val blurred = applyFastBlur(src, intensity * 0.78f)
        val out = blurred.copy(Bitmap.Config.ARGB_8888, true)
        blurred.recycle()
        val canvas = Canvas(out)
        val focusRadius = minOf(src.width, src.height) * (0.42f - intensity * 0.16f).coerceIn(0.18f, 0.45f)
        val path = android.graphics.Path().apply {
            addCircle(src.width / 2f, src.height / 2f, focusRadius, android.graphics.Path.Direction.CW)
        }
        canvas.withSave {
            clipPath(path)
            drawBitmap(src, 0f, 0f, null)
        }
        return out
    }

    private fun applyFastBlur(src: Bitmap, intensity: Float): Bitmap {
        val factor = (1f - intensity.coerceIn(0f, 1f) * 0.85f).coerceIn(0.10f, 1f)
        val dw = (src.width * factor).toInt().coerceAtLeast(8)
        val dh = (src.height * factor).toInt().coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(src, dw, dh, true)
        val blurred = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        small.recycle()
        return blurred
    }

    private fun drawTransformedClip(
        canvas: Canvas,
        bmp: Bitmap,
        transform: ClipTransform,
        canvasW: Int,
        canvasH: Int,
        colorFilter: ColorMatrixColorFilter?,
        chromaticAmt: Float = 0f,
        vignetteAmt: Float = 0f
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (transform.opacity.coerceIn(0f, 1f) * 255).toInt()
            this.colorFilter = colorFilter
        }
        val fitScale = minOf(canvasW.toFloat() / bmp.width, canvasH.toFloat() / bmp.height)
        val cx = canvasW * (0.5f + transform.offsetX)
        val cy = canvasH * (0.5f + transform.offsetY)

        canvas.withSave {
            translate(cx, cy)
            rotate(transform.rotationDeg)
            scale(fitScale * transform.scale, fitScale * transform.scale)
            if (chromaticAmt > 0.05f) {
                val shift = (bmp.width * 0.025f * chromaticAmt)
                val ghostPaint = Paint(paint).apply {
                    alpha = (paint.alpha * 0.35f).toInt()
                }
                drawBitmap(bmp, -bmp.width / 2f - shift, -bmp.height / 2f, ghostPaint)
                drawBitmap(bmp, -bmp.width / 2f + shift, -bmp.height / 2f, ghostPaint)
            }
            drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, paint)
            if (vignetteAmt > 0.05f) {
                val radius = maxOf(bmp.width, bmp.height) * 0.65f
                val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        0f,
                        0f,
                        radius,
                        intArrayOf(Color.TRANSPARENT, Color.argb((vignetteAmt * 210).toInt().coerceIn(0, 230), 0, 0, 0)),
                        floatArrayOf(0.45f, 1.0f),
                        Shader.TileMode.CLAMP
                    )
                }
                drawRect(-bmp.width / 2f, -bmp.height / 2f, bmp.width / 2f, bmp.height / 2f, vigPaint)
            }
        }
    }

    private fun loadClipFrameCached(
        clip: TimelineClip,
        localMs: Long,
        reqW: Int,
        reqH: Int,
        proxyMode: Boolean
    ): Bitmap? {
        if (clip.type == MediaType.TEXT || clip.type == MediaType.CAPTION) {
            val key = "text#${clip.id}#${clip.type}#${clip.textContent}#${clip.textColorHex}#${reqW}x$reqH"
            return frameCache.get(key) ?: renderTextOverlayBitmap(
                text = clip.textContent.ifBlank { clip.name },
                colorHex = clip.textColorHex,
                isCaption = clip.type == MediaType.CAPTION,
                w = reqW,
                h = reqH
            ).also { frameCache.put(key, it) }
        }
        if (clip.type == MediaType.GRAPHICS && clip.uriString.isBlank()) {
            val key = "gfx#${clip.id}#${clip.name}#${reqW}x$reqH"
            return frameCache.get(key) ?: renderGraphicStickerBitmap(clip.name, reqW, reqH)
                .also { frameCache.put(key, it) }
        }

        val bucketStepMs = when {
            clip.type == MediaType.IMAGE || clip.type == MediaType.GRAPHICS -> 0L
            proxyMode -> 80L
            else -> 33L
        }
        val bucketMs = if (bucketStepMs == 0L) 0L else (localMs / bucketStepMs) * bucketStepMs
        val cacheKey = "${clip.uriString}#$bucketMs#$proxyMode#${reqW}x$reqH"
        frameCache.get(cacheKey)?.let { return it }

        val path = Uri.parse(clip.uriString).path ?: return null
        if (!File(path).exists()) return null

        val bmp = when (clip.type) {
            MediaType.IMAGE, MediaType.GRAPHICS -> decodeScaledBitmap(path, reqW, reqH)
            MediaType.VIDEO -> {
                val retriever = getRetriever(path) ?: return null
                val timeUs = bucketMs * 1000L
                val raw = runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            reqW.coerceAtLeast(64),
                            reqH.coerceAtLeast(64)
                        )
                    } else {
                        retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                }.getOrNull() ?: runCatching { retriever.getFrameAtTime(0L) }.getOrNull()

                if (raw != null && (raw.width > reqW * 1.35f || raw.height > reqH * 1.35f)) {
                    val scale = minOf(reqW.toFloat() / raw.width, reqH.toFloat() / raw.height)
                    val sw = (raw.width * scale).toInt().coerceAtLeast(1)
                    val sh = (raw.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(raw, sw, sh, true)
                    raw.recycle()
                    scaled
                } else {
                    raw
                }
            }
            else -> null
        }

        if (bmp != null) {
            frameCache.put(cacheKey, bmp)
        }
        return bmp
    }

    /**
     * Pre-warms upcoming video frame buckets ahead of the playhead on background priority
     * so continuous playback hits warm LruCache entries without dropping frames or starving audio.
     */
    suspend fun prefetchUpcomingFrames(
        project: GradenProject,
        playheadMs: Long
    ) = withContext(videoRenderDispatcher) {
        val targetLongEdge = if (project.proxyEnabled) 360 else 560
        val aspect = project.width.coerceAtLeast(1).toFloat() / project.height.coerceAtLeast(1).toFloat()
        val (outW, outH) = if (aspect >= 1f) {
            targetLongEdge to (targetLongEdge / aspect).toInt().coerceAtLeast(120)
        } else {
            (targetLongEdge * aspect).toInt().coerceAtLeast(120) to targetLongEdge
        }
        val bucketStepMs = if (project.proxyEnabled) 80L else 33L
        val lookaheadOffsets = listOf(bucketStepMs, bucketStepMs * 2L, bucketStepMs * 3L)

        for (offset in lookaheadOffsets) {
            val futureMs = playheadMs + offset
            project.clips
                .filter { it.type == MediaType.VIDEO && futureMs >= it.startTimeMs && futureMs < it.endTimeMs }
                .forEach { clip ->
                    val localMs = (((futureMs - clip.startTimeMs) * clip.speed).toLong() + clip.trimStartMs)
                        .coerceIn(0L, clip.sourceDurationMs.coerceAtLeast(1L))
                    loadClipFrameCached(clip, localMs, outW, outH, project.proxyEnabled)
                }
        }
    }

    private fun renderTextOverlayBitmap(
        text: String,
        colorHex: Long,
        isCaption: Boolean,
        w: Int,
        h: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorHex.toInt()
            textSize = if (isCaption) h * 0.085f else h * 0.12f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            setShadowLayer(6f, 0f, 2f, Color.argb(180, 0, 0, 0))
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (isCaption) 175 else 120, 12, 12, 16)
        }
        val textW = paint.measureText(text)
        val baseY = if (isCaption) h * 0.84f else h * 0.5f
        val rect = RectF(
            w / 2f - textW / 2f - 20f,
            baseY - paint.textSize * 0.88f,
            w / 2f + textW / 2f + 20f,
            baseY + paint.textSize * 0.36f
        )
        canvas.drawRoundRect(rect, 12f, 12f, bgPaint)
        canvas.drawText(text, w / 2f, baseY, paint)
        return bmp
    }

    private fun renderGraphicStickerBitmap(label: String, w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val boxW = w * 0.42f
        val boxH = h * 0.24f
        val left = (w - boxW) / 2f
        val top = (h - boxH) / 2f
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                left, top, left + boxW, top + boxH,
                intArrayOf(Color.rgb(255, 145, 0), Color.rgb(234, 88, 12)),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(RectF(left, top, left + boxW, top + boxH), 18f, 18f, bg)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = boxH * 0.42f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        canvas.drawText(label.ifBlank { "GRAPHIC" }, w / 2f, top + boxH * 0.65f, textPaint)
        return bmp
    }

    suspend fun ensureStarterProject(context: Context): GradenProject = withContext(Dispatchers.IO) {
        val dir = mediaDir(context)
        val starterAudioFile = File(dir, "starter_ambient_hq.wav")
        if (!starterAudioFile.exists() || starterAudioFile.length() < 10_000L) {
            generateStarterAmbientWav(starterAudioFile, durationMs = 5000L)
        }
        val starterAudioUri = Uri.fromFile(starterAudioFile).toString()
        val starterWavePeaks = AudioWaveformExtractor.extractPeaks(starterAudioUri, 5000L)

        val existing = loadAllProjects(context)
        if (existing.isNotEmpty()) {
            val first = existing.first()
            val fixedClips = first.clips.map { c ->
                val repairedUri = if (c.id == "clip_a1_linked" && (c.uriString.endsWith(".mp4") || c.uriString.endsWith("starter_ambient.wav"))) {
                    starterAudioUri
                } else c.uriString
                val peaks = if (c.type == MediaType.AUDIO && c.waveformPeaks.isEmpty()) {
                    if (repairedUri == starterAudioUri) starterWavePeaks
                    else AudioWaveformExtractor.extractPeaks(repairedUri, c.sourceDurationMs)
                } else c.waveformPeaks
                c.copy(uriString = repairedUri, waveformPeaks = peaks)
            }
            val fixedName = if (first.name == "Graden Studio 8L") "Cut Waiver Studio" else first.name
            val repaired = if (fixedClips != first.clips || fixedName != first.name) {
                first.copy(name = fixedName, clips = fixedClips).also { saveProject(context, it) }
            } else first
            return@withContext repaired
        }

        val clip1File = File(dir, "34883118.mp4")
        val clip2File = File(dir, "39361508.mp4")
        val clip3File = File(dir, "13534138.mp4")

        val asset1 = createStarterClipAsset(context, clip1File, "34883118.mp4", StarterLook.OCEAN_AERIAL, 5000L, hasAudio = true)
        val asset2 = createStarterClipAsset(context, clip2File, "39361508.mp4", StarterLook.NEON_STREET, 4000L, hasAudio = false)
        val asset3 = createStarterClipAsset(context, clip3File, "13534138.mp4", StarterLook.AMBER_STUDIO, 3500L, hasAudio = false)
        val audioAsset = MediaAsset(
            id = "asset_starter_audio",
            name = "Studio Pulse.wav",
            uriString = starterAudioUri,
            type = MediaType.AUDIO,
            durationMs = 5000L,
            hasAudio = true,
            waveformPeaks = starterWavePeaks
        )

        val tracks = listOf(
            TimelineTrack(id = "V3", label = "V3", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "V2", label = "V2", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "V1", label = "V1", category = TrackCategory.VIDEO, isAudio = false),
            TimelineTrack(id = "A1", label = "A1", category = TrackCategory.AUDIO, isAudio = true)
        )

        val starterLinkGroup = "link_starter_v1"
        val clipV1 = TimelineClip(
            id = "clip_v1_base",
            assetId = asset1.id,
            name = asset1.name,
            uriString = asset1.uriString,
            proxyUriString = asset1.proxyPath,
            type = asset1.type,
            trackId = "V1",
            startTimeMs = 0L,
            durationMs = asset1.durationMs,
            sourceDurationMs = asset1.durationMs,
            sourceWidth = asset1.width,
            sourceHeight = asset1.height,
            linkedGroupId = starterLinkGroup,
            thumbnailPaths = listOfNotNull(asset1.thumbnailPath),
            waveformPeaks = starterWavePeaks
        )
        val clipA1 = TimelineClip(
            id = "clip_a1_linked",
            assetId = audioAsset.id,
            name = "34883118 (Audio)",
            uriString = starterAudioUri,
            type = MediaType.AUDIO,
            trackId = "A1",
            startTimeMs = 0L,
            durationMs = asset1.durationMs,
            sourceDurationMs = asset1.durationMs,
            linkedGroupId = starterLinkGroup,
            waveformPeaks = starterWavePeaks
        )
        val clipV2 = TimelineClip(
            id = "clip_v2_pip",
            assetId = asset2.id,
            name = asset2.name,
            uriString = asset2.uriString,
            proxyUriString = asset2.proxyPath,
            type = asset2.type,
            trackId = "V2",
            startTimeMs = 1000L,
            durationMs = asset2.durationMs,
            sourceDurationMs = asset2.durationMs,
            sourceWidth = asset2.width,
            sourceHeight = asset2.height,
            transform = ClipTransform(offsetX = 0.22f, offsetY = 0.14f, scale = 0.42f, rotationDeg = -4f),
            colorGrade = ColorGrade(
                lift = WheelGrade(hueX = -0.18f, hueY = 0.12f, luma = -0.05f),
                gamma = WheelGrade(hueX = 0.24f, hueY = -0.08f, luma = 0.04f),
                saturation = 62f,
                contrast = 1.18f
            ),
            thumbnailPaths = listOfNotNull(asset2.thumbnailPath)
        )
        val clipV3 = TimelineClip(
            id = "clip_v3_pip",
            assetId = asset3.id,
            name = asset3.name,
            uriString = asset3.uriString,
            proxyUriString = asset3.proxyPath,
            type = asset3.type,
            trackId = "V3",
            startTimeMs = 2000L,
            durationMs = asset3.durationMs,
            sourceDurationMs = asset3.durationMs,
            sourceWidth = asset3.width,
            sourceHeight = asset3.height,
            transform = ClipTransform(offsetX = -0.20f, offsetY = -0.06f, scale = 0.46f, rotationDeg = 5f),
            colorGrade = ColorGrade(
                temp = 85f,
                saturation = 58f,
                contrast = 1.12f
            ),
            thumbnailPaths = listOfNotNull(asset3.thumbnailPath)
        )

        val project = GradenProject(
            id = "graden_starter_1",
            name = "Cut Waiver Studio",
            fps = 30,
            width = 1920,
            height = 1080,
            aspectLabel = "16:9",
            isHdr = false,
            proxyEnabled = true,
            tracks = tracks,
            clips = listOf(clipV1, clipA1, clipV2, clipV3),
            assets = listOf(asset1, asset2, asset3, audioAsset)
        )

        val updatedClips = project.clips.map { clip ->
            val thumbs = extractClipFilmstrip(context, clip, 4)
            clip.copy(thumbnailPaths = thumbs.ifEmpty { clip.thumbnailPaths })
        }
        val finalized = project.copy(clips = updatedClips)
        saveProject(context, finalized)
        finalized
    }

    private fun generateStarterAmbientWav(outFile: File, durationMs: Long) {
        val sampleRate = 44100
        val channels = 2
        val totalFrames = ((durationMs / 1000.0) * sampleRate).toInt().coerceAtLeast(4410)
        val bytesPerFrame = channels * 2
        val dataSize = totalFrames * bytesPerFrame
        runCatching {
            FileOutputStream(outFile).use { fos ->
                fun writeIntLE(v: Int) {
                    fos.write(v and 0xFF)
                    fos.write((v shr 8) and 0xFF)
                    fos.write((v shr 16) and 0xFF)
                    fos.write((v shr 24) and 0xFF)
                }
                fun writeShortLE(v: Int) {
                    fos.write(v and 0xFF)
                    fos.write((v shr 8) and 0xFF)
                }
                // RIFF/WAVE PCM 16-bit Stereo 44.1kHz header
                fos.write("RIFF".toByteArray())
                writeIntLE(36 + dataSize)
                fos.write("WAVE".toByteArray())
                fos.write("fmt ".toByteArray())
                writeIntLE(16)
                writeShortLE(1) // PCM
                writeShortLE(channels)
                writeIntLE(sampleRate)
                writeIntLE(sampleRate * bytesPerFrame)
                writeShortLE(bytesPerFrame)
                writeShortLE(16)
                fos.write("data".toByteArray())
                writeIntLE(dataSize)

                val totalSec = durationMs / 1000.0
                val buf = ByteArray(dataSize)
                for (i in 0 until totalFrames) {
                    val t = i.toDouble() / sampleRate
                    val fadeIn = if (t < 0.28) 0.5 * (1.0 - cos(Math.PI * t / 0.28)) else 1.0
                    val fadeOut = if (t > totalSec - 0.45) {
                        val rem = ((totalSec - t) / 0.45).coerceIn(0.0, 1.0)
                        0.5 * (1.0 - cos(Math.PI * rem))
                    } else 1.0
                    val env = fadeIn * fadeOut

                    // Warm lush stereo chord (C3 + G3 + C4 + E4 + B4) with gentle stereo shimmer
                    val swell = 0.78 + 0.22 * sin(2.0 * Math.PI * 0.4 * t)
                    val baseL = 0.28 * sin(2.0 * Math.PI * 130.81 * t) +
                        0.24 * sin(2.0 * Math.PI * 196.00 * t) +
                        0.22 * sin(2.0 * Math.PI * 261.63 * t) +
                        0.16 * sin(2.0 * Math.PI * 329.63 * t) +
                        0.10 * sin(2.0 * Math.PI * 493.88 * t)
                    val baseR = 0.28 * sin(2.0 * Math.PI * 130.81 * t + 0.04) +
                        0.24 * sin(2.0 * Math.PI * 196.00 * t - 0.03) +
                        0.22 * sin(2.0 * Math.PI * 261.90 * t) +
                        0.16 * sin(2.0 * Math.PI * 330.10 * t) +
                        0.10 * sin(2.0 * Math.PI * 494.40 * t)

                    val sL = (baseL * swell * env * 13500.0).toInt().coerceIn(-32767, 32767)
                    val sR = (baseR * swell * env * 13500.0).toInt().coerceIn(-32767, 32767)
                    val offset = i * 4
                    buf[offset] = (sL and 0xFF).toByte()
                    buf[offset + 1] = ((sL shr 8) and 0xFF).toByte()
                    buf[offset + 2] = (sR and 0xFF).toByte()
                    buf[offset + 3] = ((sR shr 8) and 0xFF).toByte()
                }
                fos.write(buf)
            }
        }
    }

    private enum class StarterLook { OCEAN_AERIAL, NEON_STREET, AMBER_STUDIO }

    private fun createStarterClipAsset(
        context: Context,
        targetMp4: File,
        name: String,
        look: StarterLook,
        durationMs: Long,
        hasAudio: Boolean = false
    ): MediaAsset {
        val assetId = UUID.randomUUID().toString()
        val thumbFile = File(thumbsDir(context), "${assetId}_0.jpg")
        val proxyFile = File(proxyDir(context), "${assetId}_proxy.jpg")
        val encodedOk = if (!targetMp4.exists() || targetMp4.length() < 1024L) {
            targetMp4.delete()
            encodeProceduralMp4(targetMp4, look, durationMs)
        } else true

        val coverBmp = drawStarterFrame(480, 270, look, 0.35f)
        saveScaledJpeg(coverBmp, thumbFile, 160)
        saveScaledJpeg(coverBmp, proxyFile, 420)
        coverBmp.recycle()

        if (encodedOk && targetMp4.exists() && targetMp4.length() > 1024L) {
            return MediaAsset(
                id = assetId,
                name = name,
                uriString = Uri.fromFile(targetMp4).toString(),
                type = MediaType.VIDEO,
                durationMs = durationMs,
                width = 480,
                height = 270,
                hasAudio = hasAudio,
                thumbnailPath = thumbFile.absolutePath,
                proxyPath = proxyFile.absolutePath
            )
        }

        val pngFile = File(mediaDir(context), "${name.substringBeforeLast('.')}.png")
        val fullBmp = drawStarterFrame(960, 540, look, 0.35f)
        FileOutputStream(pngFile).use { fullBmp.compress(Bitmap.CompressFormat.PNG, 92, it) }
        fullBmp.recycle()

        return MediaAsset(
            id = assetId,
            name = pngFile.name,
            uriString = Uri.fromFile(pngFile).toString(),
            type = MediaType.IMAGE,
            durationMs = durationMs,
            width = 960,
            height = 540,
            hasAudio = false,
            thumbnailPath = thumbFile.absolutePath,
            proxyPath = proxyFile.absolutePath
        )
    }

    internal data class MuxerLifecycleState(
        val started: Boolean = false,
        val samplesWritten: Int = 0,
        val stopped: Boolean = false,
        val stopFailed: Boolean = false
    ) {
        fun shouldStopExplicitly(): Boolean = started && !stopped && !stopFailed && samplesWritten > 0
        fun shouldRelease(): Boolean = !started || stopped
    }

    internal fun argbToYuv420(
        argb: IntArray,
        width: Int,
        height: Int,
        stride: Int,
        sliceHeight: Int,
        semiPlanar: Boolean,
        outBuffer: ByteBuffer
    ): Int {
        val safeStride = stride.coerceAtLeast(width)
        val safeSlice = sliceHeight.coerceAtLeast(height)
        val yPlaneSize = safeStride * safeSlice
        val chromaRowStride = if (semiPlanar) safeStride else (safeStride / 2)
        val chromaHeight = safeSlice / 2
        val totalSize = (yPlaneSize + if (semiPlanar) safeStride * chromaHeight else chromaRowStride * chromaHeight * 2)
            .coerceAtMost(outBuffer.capacity())
        val yuv = ByteArray(totalSize)

        val uBase = yPlaneSize
        val vBase = yPlaneSize + (safeStride / 2) * chromaHeight

        for (y in 0 until height) {
            val rowOffset = y * width
            val yOutRow = y * safeStride
            for (x in 0 until width) {
                val px = argb[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                if (yOutRow + x < totalSize) {
                    yuv[yOutRow + x] = yVal.toByte()
                }

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    if (semiPlanar) {
                        val uvIdx = uBase + (y shr 1) * safeStride + x
                        if (uvIdx + 1 < totalSize) {
                            yuv[uvIdx] = uVal.toByte()
                            yuv[uvIdx + 1] = vVal.toByte()
                        }
                    } else {
                        val cIdx = (y shr 1) * (safeStride / 2) + (x shr 1)
                        if (uBase + cIdx < totalSize) yuv[uBase + cIdx] = uVal.toByte()
                        if (vBase + cIdx < totalSize) yuv[vBase + cIdx] = vVal.toByte()
                    }
                }
            }
        }

        outBuffer.clear()
        outBuffer.put(yuv, 0, totalSize)
        return totalSize
    }

    private fun pickAvcEncoderAndColorFormat(codec: MediaCodec): Int {
        val supported = runCatching {
            codec.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).colorFormats.toSet()
        }.getOrDefault(emptySet())
        return when {
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar in supported ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar in supported ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            else -> MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        }
    }

    private fun writeFlexibleImageToCodec(
        codec: MediaCodec,
        inputIndex: Int,
        argb: IntArray,
        width: Int,
        height: Int
    ): Int {
        val image = codec.getInputImage(inputIndex) ?: return 0
        val planes = image.planes
        if (planes.size < 3) return 0
        val yBuf = planes[0].buffer
        val uBuf = planes[1].buffer
        val vBuf = planes[2].buffer
        val yRowStride = planes[0].rowStride
        val yPixelStride = planes[0].pixelStride
        val uRowStride = planes[1].rowStride
        val uPixelStride = planes[1].pixelStride
        val vRowStride = planes[2].rowStride
        val vPixelStride = planes[2].pixelStride

        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val px = argb[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val yVal = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)
                val yIdx = y * yRowStride + x * yPixelStride
                if (yIdx < yBuf.limit()) yBuf.put(yIdx, yVal.toByte())

                if ((y and 1) == 0 && (x and 1) == 0) {
                    val uVal = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val vVal = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
                    val cx = x shr 1
                    val cy = y shr 1
                    val uIdx = cy * uRowStride + cx * uPixelStride
                    val vIdx = cy * vRowStride + cx * vPixelStride
                    if (uIdx < uBuf.limit()) uBuf.put(uIdx, uVal.toByte())
                    if (vIdx < vBuf.limit()) vBuf.put(vIdx, vVal.toByte())
                }
            }
        }
        val yBytes = yRowStride * height
        val uvBytes = if (uPixelStride == 2) uRowStride * (height / 2)
        else (uRowStride * (height / 2)) + (vRowStride * (height / 2))
        return yBytes + uvBytes
    }

    private fun encodeProceduralMp4(outFile: File, look: StarterLook, durationMs: Long): Boolean {
        // 256x144 is exact 16:9 and 16x16 macroblock-aligned for hardware & software AVC encoders
        val w = 256
        val h = 144
        val fps = 12
        val totalFrames = ((durationMs / 1000f) * fps).toInt().coerceIn(12, 48)
        val frameDurationUs = 1_000_000L / fps

        var codec: MediaCodec? = null
        var codecStarted = false
        var muxer: MediaMuxer? = null
        var muxerState = MuxerLifecycleState()
        var trackIndex = -1

        return try {
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            val colorFormat = pickAvcEncoderAndColorFormat(codec)
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, 600_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            codecStarted = true

            val inputFmt = runCatching { codec.inputFormat }.getOrNull()
            val stride = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_STRIDE) }
                ?.getInteger(MediaFormat.KEY_STRIDE)?.coerceAtLeast(w) ?: w
            val sliceHeight = inputFmt?.takeIf { it.containsKey(MediaFormat.KEY_SLICE_HEIGHT) }
                ?.getInteger(MediaFormat.KEY_SLICE_HEIGHT)?.coerceAtLeast(h) ?: h

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()
            val argb = IntArray(w * h)

            var frameIdx = 0
            var inputDone = false
            var outputDone = false
            var waitTries = 0
            var loopSafety = 0

            while (!outputDone && waitTries < 200 && loopSafety++ < 2000) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        if (frameIdx < totalFrames) {
                            val progress = frameIdx.toFloat() / totalFrames.toFloat()
                            val bmp = drawStarterFrame(w, h, look, progress)
                            bmp.getPixels(argb, 0, w, 0, 0, w, h)
                            bmp.recycle()

                            val ptsUs = frameIdx * frameDurationUs
                            val queuedBytes = if (colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible) {
                                writeFlexibleImageToCodec(codec, inIdx, argb, w, h)
                            } else {
                                val buf = codec.getInputBuffer(inIdx)
                                if (buf != null) {
                                    argbToYuv420(
                                        argb = argb,
                                        width = w,
                                        height = h,
                                        stride = stride,
                                        sliceHeight = sliceHeight,
                                        semiPlanar = colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
                                        outBuffer = buf
                                    )
                                } else 0
                            }

                            if (queuedBytes > 0) {
                                codec.queueInputBuffer(inIdx, 0, queuedBytes, ptsUs, 0)
                                frameIdx++
                            } else {
                                codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            }
                        } else {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                frameIdx * frameDurationUs,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        }
                    }
                }

                var madeProgress = false
                while (true) {
                    val status = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (status == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        break
                    } else if (status == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!muxerState.started) {
                            trackIndex = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerState = muxerState.copy(started = true)
                            madeProgress = true
                        }
                    } else if (status >= 0) {
                        madeProgress = true
                        val encodedData = codec.getOutputBuffer(status)
                        if (encodedData != null && bufferInfo.size > 0 && muxerState.started && trackIndex >= 0) {
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, encodedData, bufferInfo)
                                muxerState = muxerState.copy(samplesWritten = muxerState.samplesWritten + 1)
                            }
                        }
                        codec.releaseOutputBuffer(status, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                            break
                        }
                    }
                }

                if (madeProgress) {
                    waitTries = 0
                } else if (inputDone) {
                    waitTries++
                }
            }

            if (muxerState.shouldStopExplicitly()) {
                muxer.stop()
                muxerState = muxerState.copy(stopped = true)
            }

            val ok = muxerState.stopped && muxerState.samplesWritten > 0 && outFile.exists() && outFile.length() > 1024L
            if (!ok) {
                outFile.delete()
            }
            ok
        } catch (_: Throwable) {
            if (muxerState.started && !muxerState.stopped) {
                muxerState = muxerState.copy(stopFailed = true)
            }
            outFile.delete()
            false
        } finally {
            if (codecStarted) {
                runCatching { codec?.stop() }
            }
            runCatching { codec?.release() }
            if (muxer != null) {
                if (muxerState.shouldStopExplicitly()) {
                    val stopResult = runCatching { muxer.stop() }
                    muxerState = if (stopResult.isSuccess) {
                        muxerState.copy(stopped = true)
                    } else {
                        muxerState.copy(stopFailed = true)
                    }
                }
                if (muxerState.shouldRelease()) {
                    runCatching { muxer.release() }
                }
            }
        }
    }

    private fun drawStarterFrame(w: Int, h: Int, look: StarterLook, t: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val phase = t * 6.283f

        when (look) {
            StarterLook.OCEAN_AERIAL -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(42, 46, 30), Color.rgb(74, 72, 45), Color.rgb(18, 28, 32)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = Color.argb(110, 224, 218, 192)
                paint.strokeWidth = 5f
                paint.style = Paint.Style.STROKE
                for (wave in 0..4) {
                    val yBase = h * (0.25f + wave * 0.14f) + sin(phase + wave) * 8f
                    canvas.drawLine(0f, yBase, w.toFloat(), yBase - 32f + cos(phase) * 10f, paint)
                }
            }
            StarterLook.NEON_STREET -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(12, 54, 48), Color.rgb(18, 128, 92), Color.rgb(8, 22, 34)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                for (i in 0..6) {
                    val bx = (w * (0.08f + i * 0.13f) + sin(phase + i) * 6f)
                    val bw = w * 0.08f
                    paint.color = if (i % 2 == 0) Color.argb(180, 24, 210, 148) else Color.argb(160, 255, 145, 0)
                    canvas.drawRoundRect(bx, h * 0.22f, bx + bw, h * 0.85f, 6f, 6f, paint)
                }
            }
            StarterLook.AMBER_STUDIO -> {
                paint.shader = LinearGradient(
                    0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.rgb(34, 20, 48), Color.rgb(168, 52, 138), Color.rgb(245, 148, 42)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
                paint.color = Color.argb(150, 255, 198, 110)
                val cx = w * (0.35f + 0.3f * sin(phase))
                val cy = h * 0.45f
                canvas.drawCircle(cx, cy, h * 0.26f, paint)
                paint.color = Color.argb(190, 20, 16, 26)
                canvas.drawRect(0f, h * 0.68f, w.toFloat(), h.toFloat(), paint)
            }
        }
        return bmp
    }

    @OptIn(UnstableApi::class)
    fun startRealExport(
        context: Context,
        project: GradenProject,
        settings: ExportSettings,
        onStatus: (ExportStatus) -> Unit
    ): () -> Unit {
        val mainHandler = Handler(Looper.getMainLooper())
        val videoClips = project.clips
            .filter { (it.type == MediaType.VIDEO || it.type == MediaType.IMAGE || it.type == MediaType.GRAPHICS) && it.uriString.isNotBlank() }
            .sortedBy { it.startTimeMs }

        if (videoClips.isEmpty()) {
            onStatus(ExportStatus.Failed("Add at least one video or image clip to export."))
            return {}
        }

        val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "Cut Waiver")
            .apply { mkdirs() }
        val safeName = project.name.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "CutWaiver_Export" }
        val outFile = File(outDir, "${safeName}_${System.currentTimeMillis() % 10000}.${settings.format.extension}")

        val exportW = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) project.width else settings.effectiveWidth
        val exportH = if (settings.resolutionPreset == ResolutionPreset.TIMELINE) project.height else settings.effectiveHeight

        val trackMap = project.tracks.associateBy { it.id }

        val editedItems = videoClips.map { clip ->
            val builder = MediaItem.Builder().setUri(Uri.parse(clip.uriString))
            if (clip.type == MediaType.IMAGE || clip.type == MediaType.GRAPHICS) {
                builder.setImageDurationMs(clip.durationMs.coerceAtLeast(1000L))
            } else if (clip.trimStartMs > 0L || clip.durationMs < clip.sourceDurationMs) {
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs((clip.trimStartMs + clip.durationMs).coerceAtMost(clip.sourceDurationMs))
                        .build()
                )
            }

            val baseLayout = ExportLayoutCalculator.computeClipExportLayout(
                clip = clip,
                transform = TransformMath.evaluateAt(clip, clip.startTimeMs),
                projectWidth = project.width,
                projectHeight = project.height,
                exportWidth = exportW,
                exportHeight = exportH
            )

            val videoEffects = buildList {
                addAll(ColorMath.buildMedia3Effects(clip.colorGrade))

                if (clip.keyframes.isNotEmpty() || clip.transform != ClipTransform()) {
                    add(MatrixTransformation { presentationTimeUs ->
                        val localMs = (presentationTimeUs / 1000L).coerceIn(0L, clip.durationMs)
                        val eval = TransformMath.evaluateAt(clip, clip.startTimeMs + localMs)
                        val layout = ExportLayoutCalculator.computeClipExportLayout(
                            clip = clip,
                            transform = eval,
                            projectWidth = project.width,
                            projectHeight = project.height,
                            exportWidth = exportW,
                            exportHeight = exportH
                        )
                        val m = Matrix()
                        val ndcX = (layout.centerOffsetPxX / (exportW / 2f))
                        val ndcY = -(layout.centerOffsetPxY / (exportH / 2f))
                        m.postScale(eval.scale, eval.scale)
                        if (eval.rotationDeg != 0f) {
                            m.postRotate(-eval.rotationDeg)
                        }
                        m.postTranslate(ndcX, ndcY)
                        m
                    })
                } else if (baseLayout.rotationDeg != 0f) {
                    add(ScaleAndRotateTransformation.Builder().setRotationDegrees(-baseLayout.rotationDeg).build())
                }

                add(Presentation.createForWidthAndHeight(exportW, exportH, Presentation.LAYOUT_SCALE_TO_FIT))
            }

            val editedBuilder = EditedMediaItem.Builder(builder.build())
                .setEffects(Effects(emptyList(), videoEffects))
            if (clip.type == MediaType.IMAGE || clip.type == MediaType.GRAPHICS) {
                editedBuilder.setDurationUs(clip.durationMs * 1000L)
            }
            if (clip.muted || trackMap[clip.trackId]?.isMuted == true) {
                editedBuilder.setRemoveAudio(true)
            }
            editedBuilder.build()
        }

        val sequences = mutableListOf<EditedMediaItemSequence>()
        sequences.add(EditedMediaItemSequence.Builder(editedItems).build())

        // Include timeline Audio tracks in Composition export so audio renders into the final MP4/MOV
        val audioTracks = project.tracks.filter { it.isAudio && !it.isMuted }
        for (aTrack in audioTracks) {
            val trackAudioClips = project.clips
                .filter {
                    it.trackId == aTrack.id &&
                        it.type == MediaType.AUDIO &&
                        !it.muted &&
                        it.uriString.isNotBlank() &&
                        (Uri.parse(it.uriString).path?.let { p -> File(p).exists() } == true)
                }
                .sortedBy { it.startTimeMs }
            if (trackAudioClips.isEmpty()) continue

            val seqBuilder = EditedMediaItemSequence.Builder()
            var cursorMs = 0L
            for (aClip in trackAudioClips) {
                if (aClip.startTimeMs > cursorMs) {
                    seqBuilder.addGap((aClip.startTimeMs - cursorMs) * 1000L)
                }
                val itemBuilder = MediaItem.Builder().setUri(Uri.parse(aClip.uriString))
                if (aClip.trimStartMs > 0L || aClip.durationMs < aClip.sourceDurationMs) {
                    itemBuilder.setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(aClip.trimStartMs)
                            .setEndPositionMs((aClip.trimStartMs + aClip.durationMs).coerceAtMost(aClip.sourceDurationMs))
                            .build()
                    )
                }
                val audioProcessors = buildList {
                    val pitchMult = Math.pow(2.0, (aClip.pitchSemitones / 12.0)).toFloat().coerceIn(0.5f, 2.0f)
                    if (kotlin.math.abs(aClip.speed - 1f) > 0.02f || kotlin.math.abs(pitchMult - 1f) > 0.02f) {
                        add(SonicAudioProcessor().apply {
                            setSpeed(aClip.speed.coerceIn(0.25f, 2.5f))
                            setPitch(pitchMult)
                        })
                    }
                    val eqGain = (1f + (aClip.eqLowDb + aClip.eqMidDb + aClip.eqHighDb) / 48f).coerceIn(0.5f, 1.5f)
                    val targetGain = (aClip.volume * eqGain).coerceIn(0f, 1.5f)
                    if (kotlin.math.abs(targetGain - 1f) > 0.01f || aClip.fadeInMs > 0L || aClip.fadeOutMs > 0L) {
                        add(
                            ClipAudioMixProcessor(
                                clipDurationUs = aClip.durationMs * 1000L,
                                targetGain = targetGain,
                                fadeInUs = aClip.fadeInMs * 1000L,
                                fadeOutUs = aClip.fadeOutMs * 1000L
                            )
                        )
                    }
                }
                val editedAudio = EditedMediaItem.Builder(itemBuilder.build())
                    .setRemoveVideo(true)
                    .setEffects(Effects(audioProcessors, emptyList()))
                    .build()
                seqBuilder.addItem(editedAudio)
                cursorMs = aClip.endTimeMs
            }
            sequences.add(seqBuilder.build())
        }

        val composition = Composition.Builder(sequences).build()

        val mimeType = if (settings.codec == VideoCodecOption.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        var cancelled = false
        lateinit var transformer: Transformer

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                if (cancelled) return
                publishToMediaStore(context, outFile)
                onStatus(
                    ExportStatus.Completed(
                        outputPath = outFile.absolutePath,
                        fileSizeBytes = outFile.length(),
                        durationMs = exportResult.durationMs.takeIf { it > 0 } ?: project.totalDurationMs
                    )
                )
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                if (cancelled) return
                onStatus(ExportStatus.Failed(exportException.localizedMessage ?: "Export failed"))
            }
        }

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(settings.bitrateMbps.coerceIn(1, 120) * 1_000_000)
                    .build()
            )
            .setEnableFallback(true)
            .build()

        transformer = Transformer.Builder(context)
            .setVideoMimeType(mimeType)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .experimentalSetTrimOptimizationEnabled(true)
            .addListener(listener)
            .build()

        onStatus(ExportStatus.Rendering(0, "Preparing ${settings.codec.label} (${exportW}×${exportH})..."))
        transformer.start(composition, outFile.absolutePath)

        val progressHolder = ProgressHolder()
        mainHandler.post(object : Runnable {
            override fun run() {
                if (cancelled) return
                val state = transformer.getProgress(progressHolder)
                if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onStatus(ExportStatus.Rendering(progressHolder.progress.coerceIn(0, 99), "Encoding ${exportW}×${exportH}"))
                }
                if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                    mainHandler.postDelayed(this, 200L)
                }
            }
        })

        return {
            cancelled = true
            transformer.cancel()
        }
    }

    private fun publishToMediaStore(context: Context, file: File) {
        if (!file.exists() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Cut Waiver")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
    }

    private fun saveScaledJpeg(bmp: Bitmap, file: File, targetWidth: Int) {
        val w = targetWidth.coerceAtLeast(64)
        val h = (bmp.height * w / bmp.width.coerceAtLeast(1)).coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        FileOutputStream(file).use { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        if (scaled !== bmp) scaled.recycle()
    }

    private fun decodeScaledBitmap(path: String, reqW: Int, reqH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 && opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(path, decodeOpts)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }
}

@UnstableApi
private class ClipAudioMixProcessor(
    private val clipDurationUs: Long,
    private val targetGain: Float,
    private val fadeInUs: Long,
    private val fadeOutUs: Long
) : BaseAudioProcessor() {

    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val sampleRate = inputAudioFormat.sampleRate.coerceAtLeast(1)
        val channels = inputAudioFormat.channelCount.coerceAtLeast(1)
        val frameBytes = channels * 2
        val out = replaceOutputBuffer(remaining).order(ByteOrder.LITTLE_ENDIAN)
        inputBuffer.order(ByteOrder.LITTLE_ENDIAN)

        while (inputBuffer.remaining() >= frameBytes) {
            val timeUs = (processedFrames * 1_000_000L) / sampleRate
            var env = targetGain
            if (fadeInUs > 0L && timeUs < fadeInUs) {
                env *= (timeUs.toFloat() / fadeInUs.toFloat()).coerceIn(0f, 1f)
            }
            if (fadeOutUs > 0L && clipDurationUs > 0L) {
                val remainUs = (clipDurationUs - timeUs).coerceAtLeast(0L)
                if (remainUs < fadeOutUs) {
                    env *= (remainUs.toFloat() / fadeOutUs.toFloat()).coerceIn(0f, 1f)
                }
            }
            for (ch in 0 until channels) {
                val raw = inputBuffer.short.toFloat() / 32768f
                val scaled = raw * env
                val limited = if (scaled > 0.92f || scaled < -0.92f) tanh(scaled.toDouble()).toFloat() else scaled
                val pcm = (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
                out.putShort(pcm)
            }
            processedFrames++
        }
        out.flip()
    }

    override fun onFlush() {
        processedFrames = 0L
    }

    override fun onReset() {
        processedFrames = 0L
    }
}
