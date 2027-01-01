package com.example.engine.ai

import android.content.Context
import android.util.Base64
import com.example.engine.OnnxSpeechAndMaskEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.roundToInt

/**
 * Exports mono 16kHz 16-bit PCM WAV audio extracted from timeline clips or media URIs
 * so BYOK transcription endpoints (`/audio/transcriptions`) and audio-capable chat models
 * (`input_audio`) can process real audio directly.
 *
 * Security invariants:
 * - Temp files are strictly confined inside `context.cacheDir/ai_audio_tmp` and deleted after use.
 * - Upload and inline base64 payloads enforce strict byte caps to prevent OOM / oversized requests.
 */
object AudioFileExporter {

    const val SAMPLE_RATE_HZ: Int = 16_000
    const val MAX_TRANSCRIPTION_UPLOAD_BYTES: Int = 24 * 1024 * 1024 // 24 MB safety margin under OpenAI 25 MB limit
    const val MAX_INLINE_AUDIO_BYTES: Int = 4 * 1024 * 1024 // 4 MB raw WAV (~2 minutes mono 16kHz)
    private const val WAV_HEADER_BYTES = 44

    data class ExportedAudioFile(
        val file: File,
        val byteSize: Int,
        val durationMs: Long,
        val sampleRate: Int = SAMPLE_RATE_HZ
    )

    /**
     * Pure-JVM encoder converting normalized mono float PCM samples (`-1f..1f`) into a valid
     * RIFF/WAVE 16-bit little-endian byte array. Enforces [maxBytes] truncation safely on sample boundaries.
     */
    fun encodePcm16ToWav(
        samples: FloatArray,
        sampleRate: Int = SAMPLE_RATE_HZ,
        maxBytes: Int = MAX_TRANSCRIPTION_UPLOAD_BYTES
    ): ByteArray {
        val safeRate = sampleRate.coerceAtLeast(8_000)
        val maxSamples = ((maxBytes - WAV_HEADER_BYTES) / 2).coerceAtLeast(0)
        val sampleCount = samples.size.coerceAtMost(maxSamples)
        val dataSize = sampleCount * 2
        val totalSize = WAV_HEADER_BYTES + dataSize

        val out = ByteArrayOutputStream(totalSize)
        val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        header.put('R'.code.toByte())
        header.put('I'.code.toByte())
        header.put('F'.code.toByte())
        header.put('F'.code.toByte())
        header.putInt(36 + dataSize)
        header.put('W'.code.toByte())
        header.put('A'.code.toByte())
        header.put('V'.code.toByte())
        header.put('E'.code.toByte())
        header.put('f'.code.toByte())
        header.put('m'.code.toByte())
        header.put('t'.code.toByte())
        header.put(' '.code.toByte())
        header.putInt(16) // PCM fmt chunk size
        header.putShort(1) // AudioFormat = PCM (1)
        header.putShort(1) // NumChannels = Mono (1)
        header.putInt(safeRate)
        header.putInt(safeRate * 2) // ByteRate = SampleRate * NumChannels * BitsPerSample/8
        header.putShort(2) // BlockAlign = NumChannels * BitsPerSample/8
        header.putShort(16) // BitsPerSample
        header.put('d'.code.toByte())
        header.put('a'.code.toByte())
        header.put('t'.code.toByte())
        header.put('a'.code.toByte())
        header.putInt(dataSize)
        out.write(header.array())

        val pcmBuf = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val s = samples[i].coerceIn(-1f, 1f)
            val pcm = (s * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            pcmBuf.putShort(pcm)
        }
        out.write(pcmBuf.array())
        return out.toByteArray()
    }

    /**
     * Decodes audio from [uriString] (`trimStartMs`..`trimStartMs + durationMs`) to a temporary
     * mono 16kHz WAV file confined strictly inside `context.cacheDir/ai_audio_tmp`.
     * Caller MUST delete [ExportedAudioFile.file] inside a `finally` block.
     */
    suspend fun exportClipToTempWav(
        context: Context,
        uriString: String,
        trimStartMs: Long,
        durationMs: Long,
        maxBytes: Int = MAX_TRANSCRIPTION_UPLOAD_BYTES
    ): Result<ExportedAudioFile> = withContext(Dispatchers.IO) {
        runCatching {
            val samples = OnnxSpeechAndMaskEngine.extractMono16kAudio(
                context = context,
                uriString = uriString,
                trimStartMs = trimStartMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceIn(200L, 900_000L)
            )
            if (samples.isEmpty()) {
                error("Could not decode any audio samples from the selected media.")
            }
            val wavBytes = encodePcm16ToWav(samples, SAMPLE_RATE_HZ, maxBytes)
            val tmpDir = File(context.cacheDir, "ai_audio_tmp").apply { mkdirs() }
            val canonicalDir = tmpDir.canonicalFile
            val outFile = File(canonicalDir, "audio_${UUID.randomUUID()}.wav").canonicalFile
            if (!outFile.path.startsWith(canonicalDir.path + File.separator)) {
                error("Refused unsafe temp audio path.")
            }
            outFile.writeBytes(wavBytes)
            val encodedSamples = ((wavBytes.size - WAV_HEADER_BYTES) / 2).coerceAtLeast(0)
            val actualDurationMs = (encodedSamples * 1000L) / SAMPLE_RATE_HZ
            ExportedAudioFile(
                file = outFile,
                byteSize = wavBytes.size,
                durationMs = actualDurationMs,
                sampleRate = SAMPLE_RATE_HZ
            )
        }
    }

    /**
     * Decodes a short segment (capped to [MAX_INLINE_AUDIO_BYTES] raw WAV, ~125s max)
     * into a base64 `LlmAudioAttachment` suitable for OpenAI `input_audio` chat messages.
     */
    suspend fun exportInlineAudioAttachment(
        context: Context,
        label: String,
        uriString: String,
        trimStartMs: Long,
        durationMs: Long,
        maxBytes: Int = MAX_INLINE_AUDIO_BYTES
    ): Result<LlmAudioAttachment> = withContext(Dispatchers.IO) {
        runCatching {
            val maxDurMs = (((maxBytes - WAV_HEADER_BYTES) / 2L) * 1000L) / SAMPLE_RATE_HZ
            val safeDurMs = durationMs.coerceIn(200L, maxDurMs.coerceAtLeast(1000L))
            val samples = OnnxSpeechAndMaskEngine.extractMono16kAudio(
                context = context,
                uriString = uriString,
                trimStartMs = trimStartMs.coerceAtLeast(0L),
                durationMs = safeDurMs
            )
            if (samples.isEmpty()) {
                error("Could not decode audio samples for '$label'.")
            }
            val wavBytes = encodePcm16ToWav(samples, SAMPLE_RATE_HZ, maxBytes)
            val b64 = Base64.encodeToString(wavBytes, Base64.NO_WRAP)
            LlmAudioAttachment(
                label = label,
                format = "wav",
                base64Data = b64
            )
        }
    }
}
