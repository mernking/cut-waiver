package com.example.engine

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.ClipKeyframe
import com.example.model.ClipTransform
import com.example.model.KeyframeEase
import com.example.model.MediaAsset
import com.example.model.MediaType
import com.example.model.TimelineClip
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ReframeAspectTarget(
    val displayName: String,
    val aspectLabel: String,
    val ratio: Float,
    val canvasW: Int,
    val canvasH: Int
) {
    VERTICAL_9_16("9:16 Vertical", "9:16", 9f / 16f, 1080, 1920),
    SQUARE_1_1("1:1 Square", "1:1", 1f, 1080, 1080),
    PORTRAIT_4_5("4:5 Social", "4:5", 4f / 5f, 1080, 1350),
    LANDSCAPE_16_9("16:9 Wide", "16:9", 16f / 9f, 1920, 1080),
    CLASSIC_4_3("4:3 Classic", "4:3", 4f / 3f, 1440, 1080)
}

enum class ReframeSmoothness(val displayName: String, val emaAlpha: Float, val samples: Int) {
    FAST("Fast Track", 0.72f, 8),
    BALANCED("Balanced", 0.45f, 6),
    CINEMATIC("Smooth Pan", 0.28f, 5)
}

enum class ReframeApplyMode(val displayName: String, val subtitle: String) {
    PAN_AND_FILL("Pan & Fill Frame", "Tracks subject with smooth position & zoom keyframes"),
    CROP_FRAME("Crop Keyframes", "Animates crop edges around speaker without scaling up")
}

data class ReframeAnalysisResult(
    val keyframes: List<ClipKeyframe>,
    val centroids: List<Pair<Long, Pair<Float, Float>>>,
    val averageCentroid: Pair<Float, Float>
)

data class TtsVoiceInfo(
    val id: String,
    val name: String,
    val displayName: String,
    val localeTag: String,
    val languageDisplay: String,
    val qualityLabel: String,
    val isInstalled: Boolean,
    val requiresNetwork: Boolean,
    val latencyLabel: String
)

data class BrollSuggestion(
    val asset: MediaAsset,
    val reason: String,
    val suggestedAtMs: Long,
    val score: Int
)

object AiReframeEngine {

    /**
     * Computes normalized [0..1, 0..1] weighted subject centroid from a foreground alpha matte.
     */
    fun computeSubjectCentroid(alphaMatte: FloatArray, width: Int, height: Int): Pair<Float, Float> {
        if (alphaMatte.isEmpty() || width <= 0 || height <= 0 || alphaMatte.size < width * height) {
            return 0.5f to 0.45f
        }
        var sumW = 0.0
        var sumX = 0.0
        var sumY = 0.0
        for (y in 0 until height) {
            val rowOff = y * width
            val ny = (y + 0.5) / height.toDouble()
            for (x in 0 until width) {
                val a = alphaMatte[rowOff + x].coerceIn(0f, 1f)
                if (a > 0.22f) {
                    val weight = (a * a).toDouble()
                    val nx = (x + 0.5) / width.toDouble()
                    sumW += weight
                    sumX += nx * weight
                    sumY += ny * weight
                }
            }
        }
        if (sumW < 4.0) return 0.5f to 0.45f
        return (sumX / sumW).toFloat().coerceIn(0.12f, 0.88f) to
            (sumY / sumW).toFloat().coerceIn(0.12f, 0.88f)
    }

    /**
     * Smooths raw subject centroids and builds clip-local [ClipKeyframe]s that keep the detected
     * subject centered for [target]. Pure math helper usable in both production and unit tests.
     */
    fun buildReframeKeyframes(
        sourceWidth: Int,
        sourceHeight: Int,
        clipDurationMs: Long,
        rawSamples: List<Pair<Long, Pair<Float, Float>>>,
        target: ReframeAspectTarget,
        smoothness: ReframeSmoothness,
        applyMode: ReframeApplyMode,
        baseTransform: ClipTransform = ClipTransform()
    ): ReframeAnalysisResult {
        val safeDur = clipDurationMs.coerceAtLeast(300L)
        val safeW = sourceWidth.coerceAtLeast(1).toFloat()
        val safeH = sourceHeight.coerceAtLeast(1).toFloat()
        val srcAspect = safeW / safeH
        val targetAspect = target.ratio

        val samples = if (rawSamples.isEmpty()) {
            listOf(0L to (0.5f to 0.45f), safeDur to (0.5f to 0.45f))
        } else {
            rawSamples.sortedBy { it.first }
        }

        // Exponential moving average smoothing
        val smoothed = ArrayList<Pair<Long, Pair<Float, Float>>>(samples.size)
        var sx = samples.first().second.first
        var sy = samples.first().second.second
        val alpha = smoothness.emaAlpha.coerceIn(0.1f, 1f)
        for ((t, pt) in samples) {
            sx = sx + (pt.first - sx) * alpha
            sy = sy + (pt.second - sy) * alpha
            smoothed.add(t.coerceIn(0L, safeDur) to (sx.coerceIn(0.08f, 0.92f) to sy.coerceIn(0.08f, 0.92f)))
        }

        val kfs = smoothed.map { (offsetMs, centroid) ->
            val cx = centroid.first
            val cy = centroid.second
            when (applyMode) {
                ReframeApplyMode.PAN_AND_FILL -> {
                    val fillScale = if (srcAspect > targetAspect) {
                        (srcAspect / targetAspect).coerceIn(1f, 3.2f)
                    } else {
                        (targetAspect / srcAspect).coerceIn(1f, 3.2f)
                    }
                    val effScale = max(baseTransform.scale, fillScale).coerceIn(1f, 3.5f)
                    val panX = ((0.5f - cx) * (effScale * 0.75f)).coerceIn(-0.65f, 0.65f)
                    val panY = ((0.5f - cy) * (effScale * 0.55f)).coerceIn(-0.55f, 0.55f)
                    ClipKeyframe(
                        timeOffsetMs = offsetMs,
                        offsetX = panX,
                        offsetY = panY,
                        scale = effScale,
                        rotationDeg = baseTransform.rotationDeg,
                        opacity = baseTransform.opacity,
                        cropLeft = 0f,
                        cropTop = 0f,
                        cropRight = 0f,
                        cropBottom = 0f,
                        ease = KeyframeEase.SMOOTH
                    )
                }
                ReframeApplyMode.CROP_FRAME -> {
                    var cLeft = 0f
                    var cRight = 0f
                    var cTop = 0f
                    var cBottom = 0f
                    if (srcAspect > targetAspect) {
                        val keepW = (targetAspect / srcAspect).coerceIn(0.15f, 1f)
                        val totalTrim = (1f - keepW).coerceIn(0f, 0.85f)
                        val leftTarget = (cx - keepW * 0.5f).coerceIn(0f, totalTrim)
                        cLeft = leftTarget
                        cRight = (totalTrim - leftTarget).coerceIn(0f, 0.85f)
                    } else {
                        val keepH = (srcAspect / targetAspect).coerceIn(0.15f, 1f)
                        val totalTrim = (1f - keepH).coerceIn(0f, 0.85f)
                        val topTarget = (cy - keepH * 0.5f).coerceIn(0f, totalTrim)
                        cTop = topTarget
                        cBottom = (totalTrim - topTarget).coerceIn(0f, 0.85f)
                    }
                    val clamped = baseTransform.copy(
                        offsetX = 0f,
                        offsetY = 0f,
                        scale = 1f,
                        cropLeft = cLeft,
                        cropTop = cTop,
                        cropRight = cRight,
                        cropBottom = cBottom
                    ).clampedCrop()
                    ClipKeyframe(
                        timeOffsetMs = offsetMs,
                        offsetX = clamped.offsetX,
                        offsetY = clamped.offsetY,
                        scale = clamped.scale,
                        rotationDeg = clamped.rotationDeg,
                        opacity = clamped.opacity,
                        cropLeft = clamped.cropLeft,
                        cropTop = clamped.cropTop,
                        cropRight = clamped.cropRight,
                        cropBottom = clamped.cropBottom,
                        ease = KeyframeEase.SMOOTH
                    )
                }
            }
        }

        val avgX = smoothed.map { it.second.first }.average().toFloat()
        val avgY = smoothed.map { it.second.second }.average().toFloat()
        return ReframeAnalysisResult(
            keyframes = kfs,
            centroids = smoothed,
            averageCentroid = avgX to avgY
        )
    }

    suspend fun analyzeClipForAutoReframe(
        context: Context,
        clip: TimelineClip,
        target: ReframeAspectTarget,
        smoothness: ReframeSmoothness,
        applyMode: ReframeApplyMode,
        onProgress: (Int, String) -> Unit
    ): ReframeAnalysisResult = withContext(Dispatchers.Default) {
        val safeDur = clip.durationMs.coerceAtLeast(300L)
        val count = if (clip.type == MediaType.IMAGE) 2 else smoothness.samples.coerceIn(3, 10)
        val rawSamples = ArrayList<Pair<Long, Pair<Float, Float>>>(count)

        if (clip.type == MediaType.IMAGE && clip.uriString.isNotBlank()) {
            onProgress(35, "Analyzing subject framing...")
            val bmp = loadSampleBitmapForImage(context, clip.uriString)
            val centroid = if (bmp != null) {
                val matte = OnnxSpeechAndMaskEngine.computeMagicSubjectMatte(context, bmp)
                val c = computeSubjectCentroid(matte, bmp.width, bmp.height)
                bmp.recycle()
                c
            } else 0.5f to 0.45f
            rawSamples.add(0L to centroid)
            rawSamples.add(safeDur to centroid)
            onProgress(95, "Building reframe keyframes...")
        } else if (clip.type == MediaType.VIDEO && clip.uriString.isNotBlank()) {
            val retriever = MediaMetadataRetriever()
            try {
                val uri = Uri.parse(clip.uriString)
                val localFile = uri.path?.let { File(it) }?.takeIf { it.exists() }
                if (localFile != null) {
                    retriever.setDataSource(localFile.absolutePath)
                } else {
                    retriever.setDataSource(context, uri)
                }
                for (i in 0 until count) {
                    val frac = if (count == 1) 0f else i.toFloat() / (count - 1).toFloat()
                    val localMs = (safeDur * frac).roundToInt().toLong().coerceIn(0L, safeDur)
                    val srcUs = (clip.trimStartMs + (localMs * clip.speed).toLong()).coerceAtLeast(0L) * 1000L
                    val pct = 12 + (frac * 78f).roundToInt()
                    onProgress(pct, "Tracking subject (${i + 1}/$count)...")
                    val rawBmp = runCatching {
                        retriever.getFrameAtTime(srcUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.frameAtTime
                    }.getOrNull()
                    val centroid = if (rawBmp != null) {
                        val scaled = downsampleForSaliency(rawBmp, 160)
                        if (scaled !== rawBmp) rawBmp.recycle()
                        val matte = OnnxSpeechAndMaskEngine.computeMagicSubjectMatte(context, scaled)
                        val c = computeSubjectCentroid(matte, scaled.width, scaled.height)
                        scaled.recycle()
                        c
                    } else 0.5f to 0.45f
                    rawSamples.add(localMs to centroid)
                }
            } catch (_: Throwable) {
                rawSamples.clear()
                rawSamples.add(0L to (0.5f to 0.45f))
                rawSamples.add(safeDur to (0.5f to 0.45f))
            } finally {
                runCatching { retriever.release() }
            }
        } else {
            rawSamples.add(0L to (0.5f to 0.45f))
            rawSamples.add(safeDur to (0.5f to 0.45f))
        }

        onProgress(100, "Reframe ready")
        buildReframeKeyframes(
            sourceWidth = clip.sourceWidth,
            sourceHeight = clip.sourceHeight,
            clipDurationMs = safeDur,
            rawSamples = rawSamples,
            target = target,
            smoothness = smoothness,
            applyMode = applyMode,
            baseTransform = clip.transform
        )
    }

    private fun loadSampleBitmapForImage(context: Context, uriString: String): Bitmap? {
        return runCatching {
            val uri = Uri.parse(uriString)
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val localFile = uri.path?.let { File(it) }?.takeIf { it.exists() }
            val raw = if (localFile != null) {
                BitmapFactory.decodeFile(localFile.absolutePath, opts)
            } else {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            } ?: return null
            val scaled = downsampleForSaliency(raw, 160)
            if (scaled !== raw) raw.recycle()
            scaled
        }.getOrNull()
    }

    private fun downsampleForSaliency(src: Bitmap, maxEdge: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        if (max(w, h) <= maxEdge) return src
        val scale = maxEdge.toFloat() / max(w, h).toFloat()
        val dw = (w * scale).roundToInt().coerceAtLeast(16)
        val dh = (h * scale).roundToInt().coerceAtLeast(16)
        return Bitmap.createScaledBitmap(src, dw, dh, true)
    }
}

object SmartBrollEngine {

    fun suggestCutaways(
        assets: List<MediaAsset>,
        clips: List<TimelineClip>,
        targetClip: TimelineClip?,
        playheadMs: Long
    ): List<BrollSuggestion> {
        val visualAssets = assets.filter { it.type == MediaType.VIDEO || it.type == MediaType.IMAGE }
        if (visualAssets.isEmpty()) return emptyList()

        val usedAssetIds = clips.map { it.assetId }.toSet()
        val captionTokens = clips
            .filter { it.type == MediaType.CAPTION || it.type == MediaType.TEXT }
            .flatMap { it.textContent.lowercase(Locale.US).split(Regex("[^a-z0-9]+")) }
            .filter { it.length >= 3 }
            .toSet()
        val targetTokens = targetClip?.name
            ?.lowercase(Locale.US)
            ?.split(Regex("[^a-z0-9]+"))
            ?.filter { it.length >= 3 }
            ?.toSet()
            ?: emptySet()

        return visualAssets.map { asset ->
            val assetTokens = asset.name.lowercase(Locale.US).split(Regex("[^a-z0-9]+")).toSet()
            val captionMatches = assetTokens.intersect(captionTokens)
            val clipMatches = assetTokens.intersect(targetTokens)
            val isUnused = asset.id !in usedAssetIds
            var score = if (isUnused) 45 else 15
            score += captionMatches.size * 30
            score += clipMatches.size * 15
            if (asset.durationMs in 1500L..12_000L) score += 10

            val reason = when {
                captionMatches.isNotEmpty() -> "Matches caption topic: \"${captionMatches.first()}\""
                isUnused -> "Unused ${asset.type.name.lowercase(Locale.US)} cutaway in Media Bin"
                else -> "Clean cutaway option from Media Bin"
            }
            BrollSuggestion(
                asset = asset,
                reason = reason,
                suggestedAtMs = playheadMs.coerceAtLeast(0L),
                score = score
            )
        }.sortedByDescending { it.score }
    }
}

/**
 * Real on-device Android [TextToSpeech] synthesizer + Downloadable Voice Room manager.
 */
class TtsVoiceEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var initReady = false
    private val initLock = Any()

    data class CuratedVoiceLocale(
        val localeTag: String,
        val displayName: String,
        val region: String
    )

    companion object {
        val CURATED_VOICE_LOCALES: List<CuratedVoiceLocale> = listOf(
            CuratedVoiceLocale("en-US", "English (United States)", "North America"),
            CuratedVoiceLocale("en-GB", "English (United Kingdom)", "Europe"),
            CuratedVoiceLocale("en-AU", "English (Australia)", "Oceania"),
            CuratedVoiceLocale("en-NG", "English (Nigeria)", "Africa"),
            CuratedVoiceLocale("es-ES", "Spanish (Spain)", "Europe"),
            CuratedVoiceLocale("es-MX", "Spanish (Mexico)", "Latin America"),
            CuratedVoiceLocale("fr-FR", "French (France)", "Europe"),
            CuratedVoiceLocale("de-DE", "German (Germany)", "Europe"),
            CuratedVoiceLocale("it-IT", "Italian (Italy)", "Europe"),
            CuratedVoiceLocale("pt-BR", "Portuguese (Brazil)", "Latin America"),
            CuratedVoiceLocale("ja-JP", "Japanese (Japan)", "Asia"),
            CuratedVoiceLocale("ko-KR", "Korean (South Korea)", "Asia"),
            CuratedVoiceLocale("hi-IN", "Hindi (India)", "Asia"),
            CuratedVoiceLocale("zh-CN", "Chinese (Mandarin)", "Asia"),
            CuratedVoiceLocale("ar-XA", "Arabic (Standard)", "Middle East")
        )

        fun normalizeLocaleTag(locale: Locale): String {
            val lang = locale.language.ifBlank { "en" }
            val country = locale.country
            return if (country.isNotBlank()) "$lang-$country" else lang
        }

        fun formatVoiceDisplayName(voiceName: String, locale: Locale): String {
            val langName = locale.getDisplayName(Locale.getDefault()).ifBlank { locale.toLanguageTag() }
            val shortCode = voiceName.substringAfterLast('-').uppercase(Locale.US).take(6)
            return "$langName · $shortCode"
        }

        fun canInstallSystemVoiceData(context: Context): Boolean {
            val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
            return intent.resolveActivity(context.packageManager) != null
        }

        fun launchSystemVoiceInstaller(context: Context): Boolean {
            return runCatching {
                val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }

    suspend fun ensureInitialized(): Boolean = withContext(Dispatchers.Main) {
        if (tts != null && initReady) return@withContext true
        val ok = withTimeoutOrNull(5000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                var instance: TextToSpeech? = null
                instance = TextToSpeech(appContext) { status ->
                    synchronized(initLock) {
                        initReady = (status == TextToSpeech.SUCCESS)
                        if (initReady) {
                            tts = instance
                        }
                    }
                    if (cont.isActive) cont.resume(status == TextToSpeech.SUCCESS)
                }
                cont.invokeOnCancellation {
                    if (!initReady) runCatching { instance.shutdown() }
                }
            }
        } ?: false
        ok
    }

    suspend fun queryVoices(): List<TtsVoiceInfo> {
        val ready = ensureInitialized()
        if (!ready) {
            return CURATED_VOICE_LOCALES.map { pack ->
                TtsVoiceInfo(
                    id = "pack:${pack.localeTag}",
                    name = pack.localeTag,
                    displayName = pack.displayName,
                    localeTag = pack.localeTag,
                    languageDisplay = pack.region,
                    qualityLabel = "System Pack",
                    isInstalled = false,
                    requiresNetwork = false,
                    latencyLabel = "Downloadable"
                )
            }
        }
        val engine = tts ?: return emptyList()
        val rawVoices: Set<Voice> = runCatching { engine.voices ?: emptySet() }.getOrDefault(emptySet())
        val mapped = rawVoices
            .sortedWith(
                compareBy<Voice>(
                    { it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true },
                    { normalizeLocaleTag(it.locale) },
                    { -it.quality },
                    { it.name }
                )
            )
            .map { v ->
                val notInstalled = v.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true
                val qLabel = when {
                    v.quality >= Voice.QUALITY_VERY_HIGH -> "Studio HD"
                    v.quality >= Voice.QUALITY_HIGH -> "High"
                    v.quality >= Voice.QUALITY_NORMAL -> "Standard"
                    else -> "Compact"
                }
                val latLabel = when {
                    notInstalled -> "Download"
                    v.isNetworkConnectionRequired -> "Cloud Voice"
                    v.latency <= Voice.LATENCY_LOW -> "Instant"
                    else -> "On-Device"
                }
                val locTag = normalizeLocaleTag(v.locale)
                TtsVoiceInfo(
                    id = v.name,
                    name = v.name,
                    displayName = formatVoiceDisplayName(v.name, v.locale),
                    localeTag = locTag,
                    languageDisplay = v.locale.getDisplayLanguage(Locale.getDefault()).ifBlank { locTag },
                    qualityLabel = qLabel,
                    isInstalled = !notInstalled,
                    requiresNetwork = v.isNetworkConnectionRequired,
                    latencyLabel = latLabel
                )
            }
        val presentTags = mapped.map { it.localeTag.lowercase(Locale.US) }.toSet()
        val missingCurated = CURATED_VOICE_LOCALES
            .filter { it.localeTag.lowercase(Locale.US) !in presentTags }
            .map { pack ->
                TtsVoiceInfo(
                    id = "pack:${pack.localeTag}",
                    name = pack.localeTag,
                    displayName = pack.displayName,
                    localeTag = pack.localeTag,
                    languageDisplay = pack.region,
                    qualityLabel = "Language Pack",
                    isInstalled = false,
                    requiresNetwork = false,
                    latencyLabel = "Install Pack"
                )
            }
        return mapped + missingCurated
    }

    suspend fun previewVoice(voiceId: String?, sampleText: String, pitch: Float, rate: Float): Boolean {
        if (!ensureInitialized()) return false
        val engine = tts ?: return false
        applyVoiceAndProsody(engine, voiceId, pitch, rate)
        val phrase = sampleText.trim().ifBlank { "Hello! This is how my voice sounds in your video." }
        return engine.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "preview_${UUID.randomUUID()}") == TextToSpeech.SUCCESS
    }

    suspend fun synthesizeToWavFile(
        voiceId: String?,
        text: String,
        pitch: Float,
        rate: Float,
        outFile: File
    ): Result<File> {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return Result.failure(IllegalArgumentException("Enter speech text first"))
        if (!ensureInitialized()) {
            return Result.failure(IllegalStateException("On-device Speech Engine is unavailable. Install a TTS voice pack in Settings."))
        }
        val engine = tts ?: return Result.failure(IllegalStateException("TTS engine not initialized"))
        applyVoiceAndProsody(engine, voiceId, pitch, rate)
        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()

        val uttId = "tts_${UUID.randomUUID()}"
        val done = CompletableDeferred<Result<File>>()
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == uttId) {
                    if (outFile.exists() && outFile.length() > 44L) {
                        done.complete(Result.success(outFile))
                    } else {
                        done.complete(Result.failure(IllegalStateException("Synthesized audio file was empty")))
                    }
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                if (utteranceId == uttId) {
                    done.complete(Result.failure(IllegalStateException("Speech synthesis failed")))
                }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == uttId) {
                    done.complete(Result.failure(IllegalStateException("Speech synthesis error ($errorCode)")))
                }
            }
        })

        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }
        val res = engine.synthesizeToFile(cleanText, params, outFile, uttId)
        if (res != TextToSpeech.SUCCESS) {
            return Result.failure(IllegalStateException("TTS engine rejected synthesis request"))
        }
        return withTimeoutOrNull(20_000L) { done.await() }
            ?: Result.failure(IllegalStateException("Speech synthesis timed out"))
    }

    private fun applyVoiceAndProsody(engine: TextToSpeech, voiceId: String?, pitch: Float, rate: Float) {
        engine.setPitch(pitch.coerceIn(0.5f, 1.8f))
        engine.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
        if (!voiceId.isNullOrBlank()) {
            if (voiceId.startsWith("pack:")) {
                val tag = voiceId.removePrefix("pack:")
                runCatching { engine.setLanguage(Locale.forLanguageTag(tag)) }
            } else {
                val match = runCatching { engine.voices?.firstOrNull { it.name == voiceId } }.getOrNull()
                if (match != null) {
                    engine.voice = match
                }
            }
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
    }

    fun release() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        initReady = false
    }
}
