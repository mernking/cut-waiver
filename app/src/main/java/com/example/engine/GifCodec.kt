package com.example.engine

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin animated GIF89a / GIF87a codec (no Android framework dependencies so JVM tests
 * can validate real multi-frame encode/decode round trips directly).
 *
 * Supports:
 * - Probing width, height, frame count, total duration, and animation status.
 * - Decoding multi-frame GIFs with global/local color tables, GCE transparency, disposal
 *   methods (none, do-not-dispose, restore-background, restore-previous), and interlacing.
 * - Encoding animated GIF89a files with Netscape 2.0 infinite/bounded looping, median-cut
 *   adaptive 256-color quantization, per-frame centisecond delays, and spec-compliant LZW.
 */
object GifCodec {

    data class GifFrame(
        val argbPixels: IntArray,
        val width: Int,
        val height: Int,
        val delayMs: Long
    )

    data class GifMetadata(
        val width: Int,
        val height: Int,
        val frameCount: Int,
        val totalDurationMs: Long,
        val isAnimated: Boolean
    )

    data class DecodedGif(
        val width: Int,
        val height: Int,
        val frames: List<GifFrame>,
        val totalDurationMs: Long
    )

    /** Returns true if a file name, path, URI, or MIME type refers to a GIF image. */
    fun isGifSource(uriOrPath: String?, mimeType: String? = null): Boolean {
        if (!mimeType.isNullOrBlank() && mimeType.equals("image/gif", ignoreCase = true)) return true
        if (uriOrPath.isNullOrBlank()) return false
        val cleaned = uriOrPath.substringBefore('?').substringBefore('#')
        return cleaned.endsWith(".gif", ignoreCase = true)
    }

    /** Returns true when the leading bytes are a valid GIF87a or GIF89a header. */
    fun hasGifSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 6) return false
        return bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
    }

    /** Maps a playback timestamp into a decoded GIF frame index, looping cleanly when requested. */
    fun frameIndexAt(
        frames: List<GifFrame>,
        totalDurationMs: Long,
        timeMs: Long,
        loop: Boolean = true
    ): Int {
        if (frames.isEmpty()) return 0
        if (frames.size == 1 || totalDurationMs <= 0L) return 0
        val target = if (loop) {
            val mod = timeMs % totalDurationMs
            if (mod < 0L) mod + totalDurationMs else mod
        } else {
            timeMs.coerceIn(0L, totalDurationMs - 1L)
        }
        var acc = 0L
        for (i in frames.indices) {
            val d = frames[i].delayMs.coerceAtLeast(20L)
            acc += d
            if (target < acc) return i
        }
        return frames.lastIndex
    }

    fun probe(file: File): GifMetadata? {
        if (!file.exists() || !file.isFile) return null
        return runCatching { probe(file.readBytes()) }.getOrNull()
    }

    /** Fast header/block walk to extract GIF dimensions, frame count, and duration without LZW decode. */
    fun probe(bytes: ByteArray): GifMetadata? {
        if (!hasGifSignature(bytes) || bytes.size < 13) return null
        var pos = 6
        val width = u16(bytes, pos)
        val height = u16(bytes, pos + 2)
        val packed = bytes[pos + 4].toInt() and 0xFF
        val hasGct = (packed and 0x80) != 0
        val gctSize = 1 shl ((packed and 0x07) + 1)
        pos += 7
        if (hasGct) pos += gctSize * 3
        if (width <= 0 || height <= 0 || pos >= bytes.size) return null

        var frameCount = 0
        var totalDelayMs = 0L
        var currentDelayMs = 100L

        while (pos < bytes.size) {
            when (val block = bytes[pos++].toInt() and 0xFF) {
                0x3B -> break // Trailer
                0x21 -> { // Extension
                    if (pos >= bytes.size) break
                    val label = bytes[pos++].toInt() and 0xFF
                    if (label == 0xF9 && pos + 5 <= bytes.size) {
                        val blockSize = bytes[pos].toInt() and 0xFF
                        if (blockSize >= 4) {
                            val delayCs = u16(bytes, pos + 2)
                            currentDelayMs = if (delayCs <= 0) 100L else (delayCs * 10L).coerceAtLeast(20L)
                        }
                        pos += blockSize + 1
                        // Skip any unexpected trailing sub-blocks
                        while (pos < bytes.size) {
                            val sz = bytes[pos++].toInt() and 0xFF
                            if (sz == 0) break
                            pos += sz
                        }
                    } else {
                        while (pos < bytes.size) {
                            val sz = bytes[pos++].toInt() and 0xFF
                            if (sz == 0) break
                            pos += sz
                        }
                    }
                }
                0x2C -> { // Image Descriptor
                    if (pos + 9 > bytes.size) break
                    val imgPacked = bytes[pos + 8].toInt() and 0xFF
                    val hasLct = (imgPacked and 0x80) != 0
                    val lctSize = 1 shl ((imgPacked and 0x07) + 1)
                    pos += 9
                    if (hasLct) pos += lctSize * 3
                    if (pos >= bytes.size) break
                    pos++ // LZW minimum code size
                    while (pos < bytes.size) {
                        val sz = bytes[pos++].toInt() and 0xFF
                        if (sz == 0) break
                        pos += sz
                    }
                    frameCount++
                    totalDelayMs += currentDelayMs
                    currentDelayMs = 100L
                }
                else -> break
            }
        }
        if (frameCount == 0) return null
        return GifMetadata(
            width = width,
            height = height,
            frameCount = frameCount,
            totalDurationMs = totalDelayMs.coerceAtLeast(100L),
            isAnimated = frameCount > 1
        )
    }

    fun decode(file: File, maxFrames: Int = 180): DecodedGif? {
        if (!file.exists() || !file.isFile) return null
        return runCatching { decode(file.readBytes(), maxFrames) }.getOrNull()
    }

    /** Decodes all frames (up to [maxFrames]) of a GIF87a/GIF89a byte array into full-canvas ARGB buffers. */
    fun decode(bytes: ByteArray, maxFrames: Int = 180): DecodedGif? {
        if (!hasGifSignature(bytes) || bytes.size < 13) return null
        var pos = 6
        val screenW = u16(bytes, pos)
        val screenH = u16(bytes, pos + 2)
        if (screenW <= 0 || screenH <= 0 || screenW.toLong() * screenH > 16_000_000L) return null
        val packed = bytes[pos + 4].toInt() and 0xFF
        val hasGct = (packed and 0x80) != 0
        val gctCount = 1 shl ((packed and 0x07) + 1)
        pos += 7

        val globalColorTable = if (hasGct) {
            if (pos + gctCount * 3 > bytes.size) return null
            readColorTable(bytes, pos, gctCount).also { pos += gctCount * 3 }
        } else null

        val canvas = IntArray(screenW * screenH)
        var prevCanvas: IntArray? = null
        val frames = mutableListOf<GifFrame>()

        var delayMs = 100L
        var disposal = 0
        var hasTransparency = false
        var transparentIndex = -1

        while (pos < bytes.size && frames.size < maxFrames) {
            when (bytes[pos++].toInt() and 0xFF) {
                0x3B -> break // Trailer
                0x21 -> {
                    if (pos >= bytes.size) break
                    val label = bytes[pos++].toInt() and 0xFF
                    if (label == 0xF9 && pos + 5 <= bytes.size) {
                        val size = bytes[pos++].toInt() and 0xFF
                        if (size >= 4 && pos + size <= bytes.size) {
                            val flags = bytes[pos].toInt() and 0xFF
                            disposal = (flags shr 2) and 0x07
                            hasTransparency = (flags and 0x01) != 0
                            val delayCs = u16(bytes, pos + 1)
                            delayMs = if (delayCs <= 0) 100L else (delayCs * 10L).coerceAtLeast(20L)
                            transparentIndex = bytes[pos + 3].toInt() and 0xFF
                        }
                        pos += size
                        while (pos < bytes.size) {
                            val subSize = bytes[pos++].toInt() and 0xFF
                            if (subSize == 0) break
                            pos += subSize
                        }
                    } else {
                        while (pos < bytes.size) {
                            val subSize = bytes[pos++].toInt() and 0xFF
                            if (subSize == 0) break
                            pos += subSize
                        }
                    }
                }
                0x2C -> {
                    if (pos + 9 > bytes.size) break
                    val left = u16(bytes, pos)
                    val top = u16(bytes, pos + 2)
                    val imgW = u16(bytes, pos + 4)
                    val imgH = u16(bytes, pos + 6)
                    val imgPacked = bytes[pos + 8].toInt() and 0xFF
                    pos += 9

                    val hasLct = (imgPacked and 0x80) != 0
                    val interlaced = (imgPacked and 0x40) != 0
                    val lctCount = 1 shl ((imgPacked and 0x07) + 1)
                    val colorTable = if (hasLct) {
                        if (pos + lctCount * 3 > bytes.size) break
                        readColorTable(bytes, pos, lctCount).also { pos += lctCount * 3 }
                    } else globalColorTable ?: break

                    if (pos >= bytes.size) break
                    val minCodeSize = bytes[pos++].toInt() and 0xFF
                    val lzwData = readSubBlocks(bytes, pos)
                    pos = lzwData.nextPos

                    val indices = lzwDecode(lzwData.data, minCodeSize, imgW * imgH) ?: continue

                    val beforeFrame = if (disposal == 3) canvas.copyOf() else null

                    var srcIdx = 0
                    val rowsOrder = if (interlaced) buildInterlaceRows(imgH) else null
                    for (ry in 0 until imgH) {
                        val targetY = top + (rowsOrder?.get(ry) ?: ry)
                        if (targetY !in 0 until screenH) {
                            srcIdx += imgW
                            continue
                        }
                        val rowOffset = targetY * screenW
                        for (rx in 0 until imgW) {
                            val idx = indices[srcIdx++].toInt() and 0xFF
                            val targetX = left + rx
                            if (targetX in 0 until screenW && (!hasTransparency || idx != transparentIndex)) {
                                if (idx < colorTable.size) {
                                    canvas[rowOffset + targetX] = colorTable[idx]
                                }
                            }
                        }
                    }

                    frames += GifFrame(
                        argbPixels = canvas.copyOf(),
                        width = screenW,
                        height = screenH,
                        delayMs = delayMs.coerceAtLeast(20L)
                    )

                    when (disposal) {
                        2 -> { // Restore to background (transparent)
                            for (ry in 0 until imgH) {
                                val targetY = top + ry
                                if (targetY !in 0 until screenH) continue
                                val rowOffset = targetY * screenW
                                for (rx in 0 until imgW) {
                                    val targetX = left + rx
                                    if (targetX in 0 until screenW) canvas[rowOffset + targetX] = 0
                                }
                            }
                        }
                        3 -> { // Restore to previous
                            val restore = beforeFrame ?: prevCanvas
                            if (restore != null) System.arraycopy(restore, 0, canvas, 0, canvas.size)
                        }
                        else -> Unit
                    }
                    if (disposal != 3) prevCanvas = canvas.copyOf()

                    // Reset GCE state for next frame
                    delayMs = 100L
                    disposal = 0
                    hasTransparency = false
                    transparentIndex = -1
                }
                else -> break
            }
        }

        if (frames.isEmpty()) return null
        val totalMs = frames.sumOf { it.delayMs.coerceAtLeast(20L) }
        return DecodedGif(screenW, screenH, frames, totalMs)
    }

    /**
     * Encodes [frames] as a spec-compliant animated `GIF89a` stream with optional Netscape 2.0
     * looping extension (`loopCount = 0` means loop forever).
     */
    fun encodeAnimatedGif(
        frames: List<GifFrame>,
        output: OutputStream,
        loopCount: Int = 0,
        maxColors: Int = 256
    ): Boolean {
        if (frames.isEmpty()) return false
        val first = frames.first()
        val width = first.width
        val height = first.height
        if (width <= 0 || height <= 0 || width > 65535 || height > 65535) return false
        val paletteCap = maxColors.coerceIn(2, 256)

        // Header
        output.write("GIF89a".toByteArray(Charsets.US_ASCII))
        // Logical Screen Descriptor (no global color table; each frame carries an optimal local palette)
        writeU16(output, width)
        writeU16(output, height)
        output.write(0x70) // 8-bit color resolution, no global color table
        output.write(0)    // background color index
        output.write(0)    // pixel aspect ratio

        // Netscape 2.0 Application Extension for looping when animated
        if (frames.size > 1) {
            output.write(0x21)
            output.write(0xFF)
            output.write(0x0B)
            output.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
            output.write(0x03)
            output.write(0x01)
            writeU16(output, loopCount.coerceIn(0, 65535))
            output.write(0x00)
        }

        for (frame in frames) {
            if (frame.width != width || frame.height != height || frame.argbPixels.size < width * height) {
                continue
            }
            val (palette, paletteBits, indexed) = quantizeFrame(frame.argbPixels, width * height, paletteCap)
            val delayCs = (frame.delayMs.coerceAtLeast(20L) / 10.0).roundToInt().coerceIn(2, 65535)

            // Graphic Control Extension
            output.write(0x21)
            output.write(0xF9)
            output.write(0x04)
            output.write(0x04) // disposal = 1 (keep frame), no transparency
            writeU16(output, delayCs)
            output.write(0x00)
            output.write(0x00)

            // Image Descriptor
            output.write(0x2C)
            writeU16(output, 0) // left
            writeU16(output, 0) // top
            writeU16(output, width)
            writeU16(output, height)
            output.write(0x80 or ((paletteBits - 1) and 0x07))

            // Local Color Table
            val tableSize = 1 shl paletteBits
            for (i in 0 until tableSize) {
                val c = if (i < palette.size) palette[i] else 0xFF000000.toInt()
                output.write((c ushr 16) and 0xFF)
                output.write((c ushr 8) and 0xFF)
                output.write(c and 0xFF)
            }

            // LZW Compressed Image Data
            val minCodeSize = paletteBits.coerceAtLeast(2)
            output.write(minCodeSize)
            val compressed = lzwEncode(indexed, minCodeSize)
            var offset = 0
            while (offset < compressed.size) {
                val chunk = min(255, compressed.size - offset)
                output.write(chunk)
                output.write(compressed, offset, chunk)
                offset += chunk
            }
            output.write(0x00) // block terminator
        }

        output.write(0x3B) // Trailer
        output.flush()
        return true
    }

    // ------------------------------------------------------------------ Median-cut quantization

    private data class QuantizedFrame(
        val palette: IntArray,
        val paletteBits: Int,
        val indexed: ByteArray
    )

    private class ColorBox(val colors: IntArray, val start: Int, val end: Int) {
        var rMin = 255; var rMax = 0
        var gMin = 255; var gMax = 0
        var bMin = 255; var bMax = 0

        init {
            for (i in start until end) {
                val c = colors[i]
                val r = (c ushr 16) and 0xFF
                val g = (c ushr 8) and 0xFF
                val b = c and 0xFF
                if (r < rMin) rMin = r; if (r > rMax) rMax = r
                if (g < gMin) gMin = g; if (g > gMax) gMax = g
                if (b < bMin) bMin = b; if (b > bMax) bMax = b
            }
        }

        val count: Int get() = end - start
        val longestSpan: Int get() = maxOf(rMax - rMin, gMax - gMin, bMax - bMin)

        fun averageColor(): Int {
            var rSum = 0L; var gSum = 0L; var bSum = 0L
            for (i in start until end) {
                val c = colors[i]
                rSum += (c ushr 16) and 0xFF
                gSum += (c ushr 8) and 0xFF
                bSum += c and 0xFF
            }
            val n = count.coerceAtLeast(1)
            val r = (rSum / n).toInt().coerceIn(0, 255)
            val g = (gSum / n).toInt().coerceIn(0, 255)
            val b = (bSum / n).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun split(): Pair<ColorBox, ColorBox>? {
            if (count < 2) return null
            val rSpan = rMax - rMin
            val gSpan = gMax - gMin
            val bSpan = bMax - bMin
            val shift = when {
                rSpan >= gSpan && rSpan >= bSpan -> 16
                gSpan >= bSpan -> 8
                else -> 0
            }
            // O(N) 256-bucket counting sort along the widest RGB channel (zero boxing)
            val counts = IntArray(256)
            for (i in start until end) {
                counts[(colors[i] ushr shift) and 0xFF]++
            }
            val offsets = IntArray(256)
            var sum = 0
            for (b in 0..255) {
                offsets[b] = sum
                sum += counts[b]
            }
            val sorted = IntArray(count)
            for (i in start until end) {
                val c = colors[i]
                val bucket = (c ushr shift) and 0xFF
                sorted[offsets[bucket]++] = c
            }
            System.arraycopy(sorted, 0, colors, start, sorted.size)
            val mid = start + count / 2
            if (mid <= start || mid >= end) return null
            return ColorBox(colors, start, mid) to ColorBox(colors, mid, end)
        }
    }

    private fun quantizeFrame(argb: IntArray, pixelCount: Int, maxColors: Int): QuantizedFrame {
        // Sample up to 16,384 pixels evenly for fast, representative palette generation
        val sampleStep = (pixelCount / 16_384).coerceAtLeast(1)
        val sampledList = IntArray((pixelCount + sampleStep - 1) / sampleStep)
        var sCount = 0
        val uniqueQuick = HashSet<Int>(min(maxColors + 2, 300))
        var allExact = true
        var i = 0
        while (i < pixelCount) {
            val rgb = argb[i] or (0xFF shl 24)
            sampledList[sCount++] = rgb
            if (allExact) {
                uniqueQuick.add(rgb)
                if (uniqueQuick.size > maxColors) allExact = false
            }
            i += sampleStep
        }

        val palette: IntArray = if (allExact && sampleStep == 1 && uniqueQuick.isNotEmpty()) {
            uniqueQuick.toIntArray()
        } else {
            val boxes = mutableListOf(ColorBox(sampledList, 0, sCount))
            while (boxes.size < maxColors) {
                val idx = boxes.indices.filter { boxes[it].count > 1 && boxes[it].longestSpan > 0 }
                    .maxByOrNull { boxes[it].longestSpan * boxes[it].count } ?: break
                val split = boxes.removeAt(idx).split() ?: break
                boxes.add(split.first)
                boxes.add(split.second)
            }
            if (boxes.isEmpty()) intArrayOf(0xFF000000.toInt())
            else IntArray(boxes.size) { boxes[it].averageColor() }
        }

        var paletteBits = 1
        while ((1 shl paletteBits) < palette.size && paletteBits < 8) paletteBits++
        paletteBits = paletteBits.coerceIn(1, 8)

        // Direct lookup cache keyed by 15-bit quantized RGB for fast pixel mapping
        val cache = IntArray(32768) { -1 }
        val indexed = ByteArray(pixelCount)
        for (p in 0 until pixelCount) {
            val c = argb[p]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            val key = ((r ushr 3) shl 10) or ((g ushr 3) shl 5) or (b ushr 3)
            var bestIdx = cache[key]
            if (bestIdx < 0) {
                var bestDist = Int.MAX_VALUE
                var idxFound = 0
                for (k in palette.indices) {
                    val pc = palette[k]
                    val dr = r - ((pc ushr 16) and 0xFF)
                    val dg = g - ((pc ushr 8) and 0xFF)
                    val db = b - (pc and 0xFF)
                    val dist = dr * dr + dg * dg + db * db
                    if (dist < bestDist) {
                        bestDist = dist
                        idxFound = k
                        if (dist == 0) break
                    }
                }
                bestIdx = idxFound
                cache[key] = bestIdx
            }
            indexed[p] = bestIdx.toByte()
        }
        return QuantizedFrame(palette, paletteBits, indexed)
    }

    // ------------------------------------------------------------------ LZW Encoder / Decoder

    private fun lzwEncode(indices: ByteArray, minCodeSize: Int): ByteArray {
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        val maxTableSize = 4096

        val out = ByteArrayOutputStream()
        var bitBuf = 0
        var bitCount = 0

        var codeSize = minCodeSize + 1
        var nextCode = eoiCode + 1
        val table = HashMap<Int, Int>(4096)

        fun writeCode(code: Int) {
            bitBuf = bitBuf or (code shl bitCount)
            bitCount += codeSize
            while (bitCount >= 8) {
                out.write(bitBuf and 0xFF)
                bitBuf = bitBuf ushr 8
                bitCount -= 8
            }
        }

        writeCode(clearCode)
        if (indices.isEmpty()) {
            writeCode(eoiCode)
            if (bitCount > 0) out.write(bitBuf and 0xFF)
            return out.toByteArray()
        }

        var prefix = indices[0].toInt() and 0xFF
        for (i in 1 until indices.size) {
            val k = indices[i].toInt() and 0xFF
            val key = (prefix shl 8) or k
            val existing = table[key]
            if (existing != null) {
                prefix = existing
            } else {
                writeCode(prefix)
                if (nextCode < maxTableSize) {
                    table[key] = nextCode++
                    if (nextCode > (1 shl codeSize) && codeSize < 12) {
                        codeSize++
                    }
                } else {
                    writeCode(clearCode)
                    table.clear()
                    codeSize = minCodeSize + 1
                    nextCode = eoiCode + 1
                }
                prefix = k
            }
        }
        writeCode(prefix)
        writeCode(eoiCode)
        if (bitCount > 0) out.write(bitBuf and 0xFF)
        return out.toByteArray()
    }

    private fun lzwDecode(data: ByteArray, minCodeSize: Int, pixelCount: Int): ByteArray? {
        if (minCodeSize !in 1..8 || pixelCount <= 0) return null
        val clearCode = 1 shl minCodeSize
        val eoiCode = clearCode + 1
        val maxStack = 4096

        val prefix = IntArray(maxStack)
        val suffix = ByteArray(maxStack)
        val stack = ByteArray(maxStack + 1)
        for (i in 0 until clearCode) {
            suffix[i] = i.toByte()
        }

        var codeSize = minCodeSize + 1
        var codeMask = (1 shl codeSize) - 1
        var available = eoiCode + 1
        var oldCode = -1
        var firstChar = 0

        var bitBuf = 0
        var bitCount = 0
        var dataPos = 0

        val output = ByteArray(pixelCount)
        var outPos = 0
        var stackTop = 0

        while (outPos < pixelCount) {
            while (bitCount < codeSize) {
                if (dataPos >= data.size) break
                bitBuf = bitBuf or ((data[dataPos++].toInt() and 0xFF) shl bitCount)
                bitCount += 8
            }
            if (bitCount < codeSize) break
            var code = bitBuf and codeMask
            bitBuf = bitBuf ushr codeSize
            bitCount -= codeSize

            if (code == clearCode) {
                codeSize = minCodeSize + 1
                codeMask = (1 shl codeSize) - 1
                available = eoiCode + 1
                oldCode = -1
                continue
            }
            if (code == eoiCode) break

            if (oldCode == -1) {
                if (code >= available) return null
                output[outPos++] = suffix[code]
                oldCode = code
                firstChar = code
                continue
            }

            val inCode = code
            if (code >= available) {
                if (code > available || stackTop >= maxStack) break
                stack[stackTop++] = firstChar.toByte()
                code = oldCode
            }
            while (code >= clearCode && stackTop < maxStack) {
                stack[stackTop++] = suffix[code]
                code = prefix[code]
            }
            firstChar = suffix[code].toInt() and 0xFF
            if (stackTop < maxStack) stack[stackTop++] = firstChar.toByte()

            if (available < maxStack) {
                prefix[available] = oldCode
                suffix[available] = firstChar.toByte()
                available++
                if ((available and codeMask) == 0 && available < maxStack) {
                    codeSize++
                    codeMask += available
                }
            }
            oldCode = inCode

            while (stackTop > 0 && outPos < pixelCount) {
                output[outPos++] = stack[--stackTop]
            }
        }
        return output
    }

    // ------------------------------------------------------------------ Binary helpers

    private data class SubBlockData(val data: ByteArray, val nextPos: Int)

    private fun readSubBlocks(bytes: ByteArray, startPos: Int): SubBlockData {
        var pos = startPos
        val out = ByteArrayOutputStream()
        while (pos < bytes.size) {
            val len = bytes[pos++].toInt() and 0xFF
            if (len == 0) break
            val available = min(len, bytes.size - pos)
            out.write(bytes, pos, available)
            pos += available
        }
        return SubBlockData(out.toByteArray(), pos)
    }

    private fun readColorTable(bytes: ByteArray, pos: Int, count: Int): IntArray {
        val table = IntArray(count)
        var p = pos
        for (i in 0 until count) {
            val r = bytes[p++].toInt() and 0xFF
            val g = bytes[p++].toInt() and 0xFF
            val b = bytes[p++].toInt() and 0xFF
            table[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return table
    }

    private fun buildInterlaceRows(height: Int): IntArray {
        val map = IntArray(height)
        var idx = 0
        val starts = intArrayOf(0, 4, 2, 1)
        val steps = intArrayOf(8, 8, 4, 2)
        for (pass in 0..3) {
            var y = starts[pass]
            while (y < height && idx < height) {
                map[idx++] = y
                y += steps[pass]
            }
        }
        return map
    }

    private fun u16(bytes: ByteArray, pos: Int): Int =
        (bytes[pos].toInt() and 0xFF) or ((bytes[pos + 1].toInt() and 0xFF) shl 8)

    private fun writeU16(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    @Suppress("unused")
    private fun colorDistance(a: Int, b: Int): Int {
        return abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF)) +
            abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF)) +
            abs((a and 0xFF) - (b and 0xFF))
    }
}
