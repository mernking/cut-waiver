package com.example.render.export

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure-Kotlin RIFF AVI container muxer writing Motion-JPEG (`MJPG`) video frames and optional
 * 16-bit PCM (`0x0001`) audio chunks with a complete `idx1` seek index.
 */
internal class AviMuxer(
    private val outFile: File,
    private val width: Int,
    private val height: Int,
    private val fps: Int,
    private val hasAudio: Boolean,
    private val audioSampleRate: Int = 44100,
    private val audioChannels: Int = 2
) : AutoCloseable {

    private data class IndexEntry(
        val fourCc: String,
        val flags: Int,
        val offsetFromMoviListType: Int,
        val size: Int
    )

    private val raf = RandomAccessFile(outFile, "rw")
    private val entries = ArrayList<IndexEntry>()
    private var videoFrames = 0
    private var maxVideoChunkBytes = 0
    private var totalAudioBytes = 0L

    private var riffSizeOffset = 0L
    private var hdrlAvihOffset = 0L
    private var videoStrhLengthOffset = 0L
    private var videoSuggestedBufOffset = 0L
    private var audioStrhLengthOffset = 0L
    private var moviSizeOffset = 0L
    private var moviTypeOffset = 0L
    private var closed = false

    init {
        raf.setLength(0L)
        writeHeaderPlaceholder()
    }

    private fun writeHeaderPlaceholder() {
        writeAscii("RIFF")
        riffSizeOffset = raf.filePointer
        writeIntLE(0)
        writeAscii("AVI ")

        writeAscii("LIST")
        val hdrlSizePos = raf.filePointer
        writeIntLE(0)
        val hdrlStart = raf.filePointer
        writeAscii("hdrl")

        // Main AVI header ('avih') - 56 bytes
        writeAscii("avih")
        writeIntLE(56)
        hdrlAvihOffset = raf.filePointer
        val usPerFrame = (1_000_000L / fps.coerceAtLeast(1)).toInt()
        writeIntLE(usPerFrame)          // dwMicroSecPerFrame
        writeIntLE(width * height * fps) // dwMaxBytesPerSec (updated in finish)
        writeIntLE(0)                   // dwPaddingGranularity
        writeIntLE(0x10 or 0x100)       // dwFlags: AVIF_HASINDEX | AVIF_ISINTERLEAVED
        writeIntLE(0)                   // dwTotalFrames (updated in finish)
        writeIntLE(0)                   // dwInitialFrames
        writeIntLE(if (hasAudio) 2 else 1) // dwStreams
        writeIntLE(width * height)      // dwSuggestedBufferSize
        writeIntLE(width)               // dwWidth
        writeIntLE(height)              // dwHeight
        writeIntLE(0); writeIntLE(0); writeIntLE(0); writeIntLE(0) // dwReserved[4]

        // Video stream list ('strl')
        writeAscii("LIST")
        val vStrlSizePos = raf.filePointer
        writeIntLE(0)
        val vStrlStart = raf.filePointer
        writeAscii("strl")

        // Video strh - 56 bytes
        writeAscii("strh")
        writeIntLE(56)
        writeAscii("vids")
        writeAscii("MJPG")
        writeIntLE(0)                   // dwFlags
        writeShortLE(0)                 // wPriority
        writeShortLE(0)                 // wLanguage
        writeIntLE(0)                   // dwInitialFrames
        writeIntLE(1)                   // dwScale
        writeIntLE(fps.coerceAtLeast(1)) // dwRate
        writeIntLE(0)                   // dwStart
        videoStrhLengthOffset = raf.filePointer
        writeIntLE(0)                   // dwLength (frame count, updated in finish)
        videoSuggestedBufOffset = raf.filePointer
        writeIntLE(width * height)      // dwSuggestedBufferSize
        writeIntLE(-1)                  // dwQuality
        writeIntLE(0)                   // dwSampleSize
        writeShortLE(0); writeShortLE(0)
        writeShortLE(width.toShort()); writeShortLE(height.toShort())

        // Video strf (BITMAPINFOHEADER) - 40 bytes
        writeAscii("strf")
        writeIntLE(40)
        writeIntLE(40)                  // biSize
        writeIntLE(width)               // biWidth
        writeIntLE(height)              // biHeight
        writeShortLE(1)                 // biPlanes
        writeShortLE(24)                // biBitCount
        writeAscii("MJPG")              // biCompression
        writeIntLE(width * height * 3)  // biSizeImage
        writeIntLE(0); writeIntLE(0)
        writeIntLE(0); writeIntLE(0)

        val vStrlEnd = raf.filePointer
        patchIntLE(vStrlSizePos, (vStrlEnd - vStrlStart).toInt())

        if (hasAudio) {
            writeAscii("LIST")
            val aStrlSizePos = raf.filePointer
            writeIntLE(0)
            val aStrlStart = raf.filePointer
            writeAscii("strl")

            val blockAlign = (audioChannels.coerceIn(1, 2) * 2)
            val avgBytesPerSec = audioSampleRate.coerceAtLeast(8000) * blockAlign

            // Audio strh - 56 bytes
            writeAscii("strh")
            writeIntLE(56)
            writeAscii("auds")
            writeIntLE(0)               // fccHandler = 0 for PCM
            writeIntLE(0)               // dwFlags
            writeShortLE(0)             // wPriority
            writeShortLE(0)             // wLanguage
            writeIntLE(0)               // dwInitialFrames
            writeIntLE(blockAlign)      // dwScale
            writeIntLE(avgBytesPerSec)  // dwRate
            writeIntLE(0)               // dwStart
            audioStrhLengthOffset = raf.filePointer
            writeIntLE(0)               // dwLength in samples/blocks (updated in finish)
            writeIntLE(avgBytesPerSec)  // dwSuggestedBufferSize
            writeIntLE(-1)              // dwQuality
            writeIntLE(blockAlign)      // dwSampleSize
            writeShortLE(0); writeShortLE(0); writeShortLE(0); writeShortLE(0)

            // Audio strf (WAVEFORMATEX PCM) - 16 bytes
            writeAscii("strf")
            writeIntLE(16)
            writeShortLE(1)             // wFormatTag = WAVE_FORMAT_PCM
            writeShortLE(audioChannels.coerceIn(1, 2).toShort())
            writeIntLE(audioSampleRate.coerceAtLeast(8000))
            writeIntLE(avgBytesPerSec)
            writeShortLE(blockAlign.toShort())
            writeShortLE(16)            // wBitsPerSample

            val aStrlEnd = raf.filePointer
            patchIntLE(aStrlSizePos, (aStrlEnd - aStrlStart).toInt())
        }

        val hdrlEnd = raf.filePointer
        patchIntLE(hdrlSizePos, (hdrlEnd - hdrlStart).toInt())

        // Start 'movi' LIST
        writeAscii("LIST")
        moviSizeOffset = raf.filePointer
        writeIntLE(0)
        moviTypeOffset = raf.filePointer
        writeAscii("movi")
    }

    fun writeVideoFrame(jpegBytes: ByteArray) {
        if (jpegBytes.isEmpty()) return
        val chunkOffset = (raf.filePointer - moviTypeOffset).toInt()
        writeChunk("00dc", jpegBytes)
        entries += IndexEntry(
            fourCc = "00dc",
            flags = 0x10, // AVIIF_KEYFRAME
            offsetFromMoviListType = chunkOffset,
            size = jpegBytes.size
        )
        videoFrames++
        if (jpegBytes.size > maxVideoChunkBytes) maxVideoChunkBytes = jpegBytes.size
    }

    fun writeAudioPcmChunk(pcmBytes: ByteArray) {
        if (!hasAudio || pcmBytes.isEmpty()) return
        val chunkOffset = (raf.filePointer - moviTypeOffset).toInt()
        writeChunk("01wb", pcmBytes)
        entries += IndexEntry(
            fourCc = "01wb",
            flags = 0x10,
            offsetFromMoviListType = chunkOffset,
            size = pcmBytes.size
        )
        totalAudioBytes += pcmBytes.size
    }

    private fun writeChunk(fourCc: String, data: ByteArray) {
        writeAscii(fourCc)
        writeIntLE(data.size)
        raf.write(data)
        if ((data.size and 1) != 0) {
            raf.write(0) // RIFF word alignment
        }
    }

    fun finish() {
        if (closed) return
        closed = true
        val moviEnd = raf.filePointer
        patchIntLE(moviSizeOffset, (moviEnd - moviTypeOffset).toInt())

        // Write idx1 chunk
        writeAscii("idx1")
        writeIntLE(entries.size * 16)
        val idxBuf = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        for (e in entries) {
            idxBuf.clear()
            idxBuf.put(e.fourCc.toByteArray(Charsets.US_ASCII), 0, 4)
            idxBuf.putInt(e.flags)
            idxBuf.putInt(e.offsetFromMoviListType)
            idxBuf.putInt(e.size)
            raf.write(idxBuf.array())
        }

        val totalFileSize = raf.filePointer
        patchIntLE(riffSizeOffset, (totalFileSize - 8L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())

        // Patch avih fields
        val estMaxBytesPerSec = (maxVideoChunkBytes.coerceAtLeast(32_768) * fps.coerceAtLeast(1)) +
            (if (hasAudio) audioSampleRate * audioChannels * 2 else 0)
        patchIntLE(hdrlAvihOffset + 4L, estMaxBytesPerSec)
        patchIntLE(hdrlAvihOffset + 16L, videoFrames)
        patchIntLE(hdrlAvihOffset + 28L, maxVideoChunkBytes.coerceAtLeast(65_536))

        // Patch video strh
        patchIntLE(videoStrhLengthOffset, videoFrames)
        patchIntLE(videoSuggestedBufOffset, maxVideoChunkBytes.coerceAtLeast(65_536))

        // Patch audio strh
        if (hasAudio) {
            val blockAlign = (audioChannels.coerceIn(1, 2) * 2).coerceAtLeast(2)
            val totalAudioSamples = (totalAudioBytes / blockAlign).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            patchIntLE(audioStrhLengthOffset, totalAudioSamples)
        }

        raf.close()
    }

    override fun close() {
        if (!closed) {
            runCatching { finish() }
            runCatching { raf.close() }
        }
    }

    private fun writeAscii(s: String) {
        val bytes = s.toByteArray(Charsets.US_ASCII)
        require(bytes.size == 4) { "Expected 4-char FourCC, got $s" }
        raf.write(bytes)
    }

    private fun writeIntLE(v: Int) {
        val b = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        raf.write(b)
    }

    private fun writeShortLE(v: Short) {
        val b = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v).array()
        raf.write(b)
    }

    private fun patchIntLE(offset: Long, value: Int) {
        val pos = raf.filePointer
        raf.seek(offset)
        writeIntLE(value)
        raf.seek(pos)
    }
}
