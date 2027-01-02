package com.example.engine

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Represents a real audio input hardware endpoint discovered via [AudioManager.getDevices]
 * (built-in mic, wired headset, USB mic/interface, Bluetooth SCO/BLE headset, line-in, etc.).
 */
data class AudioInputDeviceOption(
    val id: Int?,
    val label: String,
    val typeLabel: String,
    val isExternal: Boolean
)

/** Finalized result returned when a recording session stops. */
data class RecordedAudioResult(
    val file: File,
    val durationMs: Long,
    val sampleRate: Int,
    val waveformPeaks: List<Float>,
    val inputLabel: String
)

/**
 * Real hardware microphone recorder for armed audio tracks.
 *
 * - Enumerates all available internal & external input devices via [AudioManager].
 * - Routes capture to the selected [AudioDeviceInfo] via [AudioRecord.setPreferredDevice].
 * - Writes standard 16-bit PCM mono RIFF/WAVE files with real-time RMS level metering and
 *   downsampled waveform peaks so recorded clips drop straight onto the timeline and export.
 */
class AudioTrackRecorder {

    private val isRecordingFlag = AtomicBoolean(false)
    private var workerThread: Thread? = null
    private var activeRecord: AudioRecord? = null
    private var outputFile: File? = null
    private var activeSampleRate: Int = 44100
    private var startElapsedMs: Long = 0L
    private var activeInputLabel: String = "System Default"
    private val livePeaks = mutableListOf<Float>()
    private val peaksLock = Any()

    val isRecording: Boolean
        get() = isRecordingFlag.get()

    /**
     * Starts live microphone capture into [destFile].
     * Calls [onProgress] periodically on the capture thread with `(elapsedMs, normalizedLevel0to1)`.
     */
    @SuppressLint("MissingPermission")
    fun start(
        context: Context,
        destFile: File,
        preferredDeviceId: Int? = null,
        onProgress: (elapsedMs: Long, level: Float) -> Unit,
        onError: (String) -> Unit
    ): Result<String> {
        if (!hasRecordPermission(context)) {
            return Result.failure(SecurityException("Microphone permission is required to record audio."))
        }
        if (isRecordingFlag.get()) {
            return Result.failure(IllegalStateException("Already recording."))
        }

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val matchedDevice = if (preferredDeviceId != null && audioManager != null) {
            audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
                .firstOrNull { it.id == preferredDeviceId }
        } else null

        val inputLabel = matchedDevice?.let { describeDevice(it).label } ?: "System Default"

        var selectedRate = 44100
        var recorder: AudioRecord? = null
        var minBuf = 0
        for (rate in CANDIDATE_SAMPLE_RATES) {
            val mb = AudioRecord.getMinBufferSize(
                rate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (mb <= 0) continue
            val bufSize = max(mb * 2, rate / 5 * 2) // >= ~200ms buffer
            val candidate = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    rate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                selectedRate = rate
                minBuf = bufSize
                recorder = candidate
                break
            } else {
                runCatching { candidate?.release() }
            }
        }

        if (recorder == null) {
            return Result.failure(IllegalStateException("Unable to initialize microphone input on this device."))
        }

        if (matchedDevice != null) {
            runCatching { recorder.setPreferredDevice(matchedDevice) }
        }

        // Prepare destination file with placeholder 44-byte WAV header
        destFile.parentFile?.mkdirs()
        RandomAccessFile(destFile, "rw").use { raf ->
            raf.setLength(0L)
            raf.write(buildWavHeader(dataSizeBytes = 0L, sampleRate = selectedRate, channels = 1, bitsPerSample = 16))
        }

        return runCatching {
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                recorder.release()
                error("Microphone failed to start recording.")
            }
            activeRecord = recorder
            outputFile = destFile
            activeSampleRate = selectedRate
            activeInputLabel = inputLabel
            startElapsedMs = SystemClock.elapsedRealtime()
            synchronized(peaksLock) { livePeaks.clear() }
            isRecordingFlag.set(true)

            val readBufSize = min(max(minBuf / 4, 1024), 4096)
            val shortBuf = ShortArray(readBufSize)
            val byteBuf = ByteArray(readBufSize * 2)

            workerThread = Thread({
                var totalDataBytes = 0L
                var lastReportMs = 0L
                var bucketMax = 0f
                var bucketSamples = 0
                val samplesPerPeak = max(1, selectedRate / 18) // ~18 peaks/sec before downsampling
                try {
                    RandomAccessFile(destFile, "rw").use { raf ->
                        raf.seek(WAV_HEADER_SIZE.toLong())
                        while (isRecordingFlag.get()) {
                            val read = recorder.read(shortBuf, 0, shortBuf.size)
                            if (read > 0) {
                                var sumSq = 0.0
                                var peakAbs = 0f
                                var bi = 0
                                for (i in 0 until read) {
                                    val s = shortBuf[i]
                                    val v = s.toInt()
                                    byteBuf[bi++] = (v and 0xFF).toByte()
                                    byteBuf[bi++] = ((v ushr 8) and 0xFF).toByte()
                                    val norm = abs(v) / 32768f
                                    sumSq += norm * norm
                                    if (norm > peakAbs) peakAbs = norm
                                    if (norm > bucketMax) bucketMax = norm
                                    bucketSamples++
                                    if (bucketSamples >= samplesPerPeak) {
                                        synchronized(peaksLock) {
                                            if (livePeaks.size < 4096) livePeaks.add(bucketMax.coerceIn(0f, 1f))
                                        }
                                        bucketMax = 0f
                                        bucketSamples = 0
                                    }
                                }
                                raf.write(byteBuf, 0, bi)
                                totalDataBytes += bi.toLong()

                                val now = SystemClock.elapsedRealtime()
                                if (now - lastReportMs >= 55L) {
                                    lastReportMs = now
                                    val rms = sqrt(sumSq / read).toFloat()
                                    val level = computeNormalizedMeterLevel(rms, peakAbs)
                                    onProgress(max(0L, now - startElapsedMs), level)
                                }
                            } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                                onError("Microphone read interrupted ($read).")
                                break
                            }
                        }
                        if (bucketSamples > 0) {
                            synchronized(peaksLock) {
                                livePeaks.add(bucketMax.coerceIn(0f, 1f))
                            }
                        }
                        // Backfill exact RIFF/data sizes into WAV header
                        raf.seek(0L)
                        raf.write(
                            buildWavHeader(
                                dataSizeBytes = totalDataBytes,
                                sampleRate = selectedRate,
                                channels = 1,
                                bitsPerSample = 16
                            )
                        )
                    }
                } catch (t: Throwable) {
                    onError(t.message ?: "Recording failed while writing audio file.")
                } finally {
                    isRecordingFlag.set(false)
                    runCatching { recorder.stop() }
                    runCatching { recorder.release() }
                }
            }, "graden-audio-recorder").apply {
                priority = Thread.MAX_PRIORITY - 1
                start()
            }

            inputLabel
        }.onFailure {
            runCatching { recorder.release() }
            isRecordingFlag.set(false)
        }
    }

    /** Stops the active recording session, finalizes the WAV header, and returns the recorded clip metadata. */
    fun stop(): RecordedAudioResult? {
        if (!isRecordingFlag.get() && workerThread == null) return null
        isRecordingFlag.set(false)
        val t = workerThread
        workerThread = null
        runCatching { t?.join(2500L) }
        val file = outputFile
        outputFile = null
        activeRecord = null
        if (file == null || !file.exists() || file.length() <= WAV_HEADER_SIZE.toLong()) {
            return null
        }
        val dataBytes = (file.length() - WAV_HEADER_SIZE.toLong()).coerceAtLeast(0L)
        val bytesPerSec = (activeSampleRate * 2L).coerceAtLeast(1L)
        val durMs = ((dataBytes * 1000L) / bytesPerSec).coerceAtLeast(50L)
        val rawPeaks = synchronized(peaksLock) { livePeaks.toList() }
        val normalizedPeaks = resamplePeaks(rawPeaks, targetCount = 120)
        return RecordedAudioResult(
            file = file,
            durationMs = durMs,
            sampleRate = activeSampleRate,
            waveformPeaks = normalizedPeaks,
            inputLabel = activeInputLabel
        )
    }

    fun cancel() {
        val file = outputFile
        stop()
        runCatching { file?.delete() }
    }

    companion object {
        const val WAV_HEADER_SIZE = 44
        private val CANDIDATE_SAMPLE_RATES = intArrayOf(44100, 48000, 16000)

        fun hasRecordPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED

        /** Discovers all real internal & external microphones / audio input endpoints on the device. */
        fun listInputDevices(context: Context): List<AudioInputDeviceOption> {
            val out = mutableListOf(
                AudioInputDeviceOption(
                    id = null,
                    label = "System Default",
                    typeLabel = "Auto",
                    isExternal = false
                )
            )
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return out
            val inputs = runCatching {
                audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            }.getOrNull() ?: return out

            val seenLabels = mutableMapOf<String, Int>()
            for (info in inputs) {
                val base = describeDevice(info)
                val count = (seenLabels[base.label] ?: 0) + 1
                seenLabels[base.label] = count
                val finalLabel = if (count > 1) "${base.label} #$count" else base.label
                out.add(base.copy(label = finalLabel))
            }
            return out
        }

        private fun describeDevice(info: AudioDeviceInfo): AudioInputDeviceOption {
            val (typeLabel, isExternal) = classifyInputType(info.type)
            val prodName = runCatching { info.productName?.toString()?.trim().orEmpty() }.getOrDefault("")
            val label = if (prodName.isNotBlank() && !prodName.equals("android", ignoreCase = true)) {
                "$typeLabel ($prodName)"
            } else {
                typeLabel
            }
            return AudioInputDeviceOption(
                id = info.id,
                label = label,
                typeLabel = typeLabel,
                isExternal = isExternal
            )
        }

        private fun classifyInputType(type: Int): Pair<String, Boolean> = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in Mic" to false
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired Headset Mic" to true
            AudioDeviceInfo.TYPE_USB_DEVICE -> "USB Audio Input" to true
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB Accessory Mic" to true
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth Mic" to true
            AudioDeviceInfo.TYPE_LINE_ANALOG -> "Analog Line-In" to true
            AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital Line-In" to true
            AudioDeviceInfo.TYPE_AUX_LINE -> "Aux Line-In" to true
            AudioDeviceInfo.TYPE_HDMI -> "HDMI Audio" to true
            AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony Input" to false
            AudioDeviceInfo.TYPE_FM_TUNER -> "FM Tuner" to true
            AudioDeviceInfo.TYPE_TV_TUNER -> "TV Tuner" to true
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && type == AudioDeviceInfo.TYPE_USB_HEADSET) {
                    "USB Headset Mic" to true
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_BLE_HEADSET) {
                    "BLE Headset Mic" to true
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HDMI_ARC) {
                    "HDMI ARC" to true
                } else {
                    "Audio Input" to true
                }
            }
        }

        /**
         * Builds a canonical 44-byte RIFF/WAVE PCM header (pure-JVM, unit-testable).
         */
        fun buildWavHeader(
            dataSizeBytes: Long,
            sampleRate: Int,
            channels: Int = 1,
            bitsPerSample: Int = 16
        ): ByteArray {
            val safeData = dataSizeBytes.coerceIn(0L, 0x7FFF_FFC0L)
            val byteRate = sampleRate.toLong() * channels * (bitsPerSample / 8)
            val blockAlign = (channels * (bitsPerSample / 8)).toShort()
            val buf = ByteBuffer.allocate(WAV_HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("RIFF".toByteArray(Charsets.US_ASCII))
            buf.putInt((safeData + 36L).toInt())
            buf.put("WAVE".toByteArray(Charsets.US_ASCII))
            buf.put("fmt ".toByteArray(Charsets.US_ASCII))
            buf.putInt(16) // PCM fmt chunk size
            buf.putShort(1) // PCM format tag = 1
            buf.putShort(channels.toShort())
            buf.putInt(sampleRate)
            buf.putInt(byteRate.toInt())
            buf.putShort(blockAlign)
            buf.putShort(bitsPerSample.toShort())
            buf.put("data".toByteArray(Charsets.US_ASCII))
            buf.putInt(safeData.toInt())
            return buf.array()
        }

        /** Converts linear RMS + peak amplitude (`0..1`) into a smooth studio dBFS meter level (`0..1`). */
        fun computeNormalizedMeterLevel(rms: Float, peak: Float = rms): Float {
            val blended = max(rms, peak * 0.65f).coerceIn(0f, 1f)
            if (blended <= 1e-4f) return 0f
            val db = (20.0 * log10(blended.toDouble())).toFloat()
            return ((db + 54f) / 54f).coerceIn(0f, 1f)
        }

        /** Resamples raw live peaks into a fixed-length normalized list for timeline clip waveforms. */
        fun resamplePeaks(raw: List<Float>, targetCount: Int = 120): List<Float> {
            if (raw.isEmpty() || targetCount <= 0) return emptyList()
            val maxPeak = raw.maxOrNull()?.coerceAtLeast(0.05f) ?: 1f
            return List(targetCount) { i ->
                val start = (i * raw.size) / targetCount
                val end = max(start + 1, ((i + 1) * raw.size) / targetCount).coerceAtMost(raw.size)
                var m = 0f
                for (j in start until end) {
                    if (raw[j] > m) m = raw[j]
                }
                (m / maxPeak).coerceIn(0.05f, 1f)
            }
        }
    }
}
