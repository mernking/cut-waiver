package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.model.CaptionStylePreset
import com.example.model.CaptionWordTiming
import com.example.model.CustomFontEntry
import com.example.model.MediaType
import com.example.model.TextAlignMode
import com.example.model.TimelineClip
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * YouTube-style Caption & Text renderer, SRT subtitle importer, and Custom Font (.ttf/.otf) manager.
 */
object SrtParserAndFontEngine {

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun computeWordTimings(text: String, durationMs: Long): List<CaptionWordTiming> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val safeDur = durationMs.coerceAtLeast(250L)
        val totalChars = words.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1)
        var cursor = 0L
        return words.mapIndexed { idx, w ->
            val share = if (idx == words.lastIndex) {
                (safeDur - cursor).coerceAtLeast(40L)
            } else {
                ((safeDur * w.length.coerceAtLeast(1)) / totalChars).coerceAtLeast(40L)
            }
            val start = cursor
            val end = (start + share).coerceAtMost(safeDur)
            cursor = end
            CaptionWordTiming(word = w, startMs = start, endMs = end)
        }
    }

    fun parseSrtContent(
        srtText: String,
        trackId: String,
        defaultColorHex: Long = 0xFFFFFFFF
    ): List<TimelineClip> {
        val normalized = srtText.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return emptyList()

        val timeRegex = Regex(
            """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
        )
        val blocks = normalized.split(Regex("\n\\s*\n"))
        val clips = ArrayList<TimelineClip>()

        for (block in blocks) {
            val lines = block.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val timeIdx = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeIdx < 0) continue
            val match = timeRegex.find(lines[timeIdx]) ?: continue
            val startMs = parseSrtTimestamp(
                match.groupValues[1], match.groupValues[2], match.groupValues[3], match.groupValues[4]
            )
            val endMs = parseSrtTimestamp(
                match.groupValues[5], match.groupValues[6], match.groupValues[7], match.groupValues[8]
            )
            val durMs = (endMs - startMs).coerceAtLeast(250L)
            val captionText = lines.drop(timeIdx + 1)
                .joinToString("\n")
                .replace(Regex("<[^>]+>"), "")
                .trim()
            if (captionText.isBlank()) continue

            clips.add(
                TimelineClip(
                    id = UUID.randomUUID().toString(),
                    assetId = "srt-${clips.size + 1}",
                    name = captionText.take(26).replace('\n', ' '),
                    uriString = "",
                    type = MediaType.CAPTION,
                    trackId = trackId,
                    startTimeMs = startMs.coerceAtLeast(0L),
                    durationMs = durMs,
                    sourceDurationMs = durMs,
                    textContent = captionText,
                    textColorHex = defaultColorHex,
                    textStylePreset = CaptionStylePreset.YOUTUBE_CLASSIC,
                    wordTimings = computeWordTimings(captionText, durMs)
                )
            )
        }
        return clips.sortedBy { it.startTimeMs }
    }

    private fun parseSrtTimestamp(h: String, m: String, s: String, ms: String): Long {
        val hh = h.toLongOrNull() ?: 0L
        val mm = m.toLongOrNull() ?: 0L
        val ss = s.toLongOrNull() ?: 0L
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return hh * 3_600_000L + mm * 60_000L + ss * 1_000L + millis
    }

    fun importCustomFontUri(context: Context, uri: Uri): CustomFontEntry? {
        return runCatching {
            val fontsDir = File(context.filesDir, "graden_fonts").apply { mkdirs() }
            var displayName = "Custom Font"
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) {
                    displayName = c.getString(idx) ?: displayName
                }
            }
            val cleanBase = displayName
                .substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9 _-]"), "")
                .trim()
                .ifBlank { "Font_${System.currentTimeMillis()}" }
            val ext = displayName.substringAfterLast('.', "ttf").lowercase().let {
                if (it == "otf" || it == "ttf") it else "ttf"
            }
            val outFile = File(fontsDir, "${cleanBase}_${System.currentTimeMillis() % 10000}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output -> input.copyTo(output) }
            } ?: return null

            // Validate Typeface loads safely on Android
            val tf = Typeface.createFromFile(outFile)
            typefaceCache[outFile.absolutePath] = tf
            CustomFontEntry(name = cleanBase, filePath = outFile.absolutePath)
        }.getOrNull()
    }

    fun listInstalledFonts(context: Context): List<CustomFontEntry> {
        val fontsDir = File(context.filesDir, "graden_fonts")
        if (!fontsDir.exists()) return emptyList()
        return fontsDir.listFiles()
            ?.filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) }
            ?.sortedBy { it.nameWithoutExtension.lowercase() }
            ?.mapNotNull { file ->
                val tf = runCatching {
                    typefaceCache[file.absolutePath] ?: Typeface.createFromFile(file).also {
                        typefaceCache[file.absolutePath] = it
                    }
                }.getOrNull() ?: return@mapNotNull null
                val cleanName = file.nameWithoutExtension
                    .replace(Regex("_[0-9a-fA-F]{4,8}$"), "")
                    .ifBlank { file.nameWithoutExtension }
                CustomFontEntry(name = cleanName, filePath = file.absolutePath)
            }
            ?.distinctBy { it.name.lowercase() }
            ?: emptyList()
    }

    fun scanFontFolderTreeUri(context: Context, treeUri: Uri): List<CustomFontEntry> {
        val fontsDir = File(context.filesDir, "graden_fonts").apply { mkdirs() }
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return listInstalledFonts(context)
        val queue = ArrayDeque<String>().apply { add(rootDocId) }
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        var scannedCount = 0
        while (queue.isNotEmpty() && scannedCount < 400) {
            val parentId = queue.removeFirst()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (c.moveToNext() && scannedCount < 400) {
                        val childId = if (idIdx >= 0) c.getString(idIdx) else continue
                        val displayName = if (nameIdx >= 0) c.getString(nameIdx) ?: "" else ""
                        val mime = if (mimeIdx >= 0) c.getString(mimeIdx) ?: "" else ""
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            queue.add(childId)
                        } else {
                            val ext = displayName.substringAfterLast('.', "").lowercase()
                            if (ext == "ttf" || ext == "otf") {
                                scannedCount++
                                val cleanBase = displayName
                                    .substringBeforeLast('.')
                                    .replace(Regex("[^a-zA-Z0-9 _-]"), "")
                                    .trim()
                                    .ifBlank { "Font_$scannedCount" }
                                val hashTag = Integer.toHexString(childId.hashCode()).takeLast(6)
                                val outFile = File(fontsDir, "${cleanBase}_$hashTag.$ext")
                                if (!outFile.exists() || outFile.length() == 0L) {
                                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childId)
                                    runCatching {
                                        context.contentResolver.openInputStream(docUri)?.use { input ->
                                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                                        }
                                        val tf = Typeface.createFromFile(outFile)
                                        typefaceCache[outFile.absolutePath] = tf
                                    }.onFailure {
                                        outFile.delete()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return listInstalledFonts(context)
    }

    fun loadTypefaceForUi(filePath: String?, fontName: String = "System Bold"): Typeface? {
        if (!filePath.isNullOrBlank()) {
            val cached = typefaceCache[filePath]
            if (cached != null) return cached
            val loaded = runCatching {
                val f = File(filePath)
                if (f.exists()) Typeface.createFromFile(f).also { typefaceCache[filePath] = it } else null
            }.getOrNull()
            if (loaded != null) return loaded
        }
        return when (fontName.lowercase()) {
            "serif", "editorial serif" -> Typeface.SERIF
            "monospace", "typewriter" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
    }

    /**
     * Computes tight normalized width/height fractions [0..1] for TEXT and CAPTION clips
     * so transform gizmos hug the rendered label instead of the full 1920x1080 canvas.
     */
    fun measureNormalizedBounds(clip: TimelineClip): Pair<Float, Float> {
        val rawText = clip.textContent.ifBlank { clip.name }.trim().ifEmpty { "Text" }
        val textScale = clip.textScale.coerceIn(0.45f, 3.0f)
        val longestParagraphLine = rawText.split('\n')
            .maxOfOrNull { it.trim().length }
            ?.coerceAtLeast(3) ?: 4
        val approxCharsPerWrappedLine = (26f / textScale.coerceAtLeast(0.6f)).toInt().coerceIn(8, 38)
        val wrappedLines = rawText.split('\n').sumOf { p ->
            val len = p.trim().length.coerceAtLeast(1)
            ceil(len.toFloat() / approxCharsPerWrappedLine.toFloat()).toInt().coerceAtLeast(1)
        }.coerceIn(1, 6)

        val charFraction = 0.025f * textScale
        val rawNormW = (min(longestParagraphLine, approxCharsPerWrappedLine) * charFraction + 0.14f)
            .coerceIn(0.22f, 0.92f)
        val lineHeightFrac = 0.088f * textScale
        val rawNormH = (wrappedLines * lineHeightFrac + 0.085f)
            .coerceIn(0.11f, 0.86f)
        return rawNormW to rawNormH
    }

    fun resolveTypeface(clip: TimelineClip): Typeface {
        val style = when {
            clip.textIsBold && clip.textIsItalic -> Typeface.BOLD_ITALIC
            clip.textIsBold -> Typeface.BOLD
            clip.textIsItalic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val path = clip.fontFilePath
        if (!path.isNullOrBlank()) {
            val cached = typefaceCache[path] ?: runCatching {
                val f = File(path)
                if (f.exists()) Typeface.createFromFile(f).also { typefaceCache[path] = it } else null
            }.getOrNull()
            if (cached != null) return Typeface.create(cached, style)
        }
        val base = when (clip.fontName.lowercase()) {
            "serif", "editorial serif" -> Typeface.SERIF
            "monospace", "typewriter" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }
        return Typeface.create(base, style)
    }

    fun activeWordIndex(clip: TimelineClip, localMs: Long): Int {
        val timings = clip.wordTimings.ifEmpty {
            computeWordTimings(clip.textContent, clip.durationMs)
        }
        if (timings.isEmpty()) return -1
        return timings.indexOfFirst { localMs in it.startMs..it.endMs }
            .let { idx -> if (idx >= 0) idx else if (localMs >= timings.last().endMs) timings.lastIndex else 0 }
    }

    fun renderYouTubeCaptionBitmap(
        clip: TimelineClip,
        localMs: Long,
        w: Int,
        h: Int
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rawText = clip.textContent.ifBlank { clip.name }.trim()
        if (rawText.isEmpty()) return bmp

        val refScale = min(w, h) / 720f
        val textSizePx = (44f * refScale * clip.textScale.coerceIn(0.45f, 3.0f)).coerceAtLeast(14f)
        val tf = resolveTypeface(clip)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = textSizePx
            color = clip.textColorHex.toInt()
        }
        val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = textSizePx
            style = Paint.Style.STROKE
            strokeWidth = max(3.5f * refScale * clip.textScale, 2f)
            strokeJoin = Paint.Join.ROUND
            color = clip.textOutlineColorHex.toInt()
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = clip.textBgColorHex.toInt()
        }
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = clip.textHighlightColorHex.toInt()
        }

        val maxLineW = w * 0.84f
        val lines = wrapTextLines(rawText, textPaint, maxLineW)
        val fm = textPaint.fontMetrics
        val lineH = (fm.descent - fm.ascent) * 1.24f
        val padH = textSizePx * 0.42f
        val padV = textSizePx * 0.24f
        val totalBlockH = lines.size * lineH + padV * 2f
        val blockCenterY = h * 0.5f
        val startTop = blockCenterY - totalBlockH * 0.5f

        val activeWord = if (clip.textStylePreset == CaptionStylePreset.KARAOKE_POP ||
            clip.textStylePreset == CaptionStylePreset.PILL_HIGHLIGHT
        ) activeWordIndex(clip, localMs) else -1

        var globalWordIdx = 0

        lines.forEachIndexed { lineIdx, line ->
            val lineW = textPaint.measureText(line)
            val lineStartX = when (clip.textAlign) {
                TextAlignMode.LEFT -> w * 0.09f
                TextAlignMode.CENTER -> (w - lineW) * 0.5f
                TextAlignMode.RIGHT -> w * 0.91f - lineW
            }
            val baselineY = startTop + padV + lineIdx * lineH - fm.ascent
            val boxRect = RectF(
                lineStartX - padH,
                baselineY + fm.ascent - padV * 0.65f,
                lineStartX + lineW + padH,
                baselineY + fm.descent + padV * 0.65f
            )

            when (clip.textStylePreset) {
                CaptionStylePreset.NONE -> {
                    canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.YOUTUBE_CLASSIC -> {
                    canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.PILL_HIGHLIGHT -> {
                    canvas.drawRoundRect(boxRect, boxRect.height() * 0.48f, boxRect.height() * 0.48f, bgPaint)
                    drawWordsWithActiveHighlight(
                        canvas, line, lineStartX, baselineY, fm, textPaint, highlightPaint,
                        clip.textHighlightColorHex.toInt(), activeWord, globalWordIdx, pillPerWord = true, refScale = refScale
                    )
                }
                CaptionStylePreset.KARAOKE_POP -> {
                    val softBox = Paint(bgPaint).apply {
                        color = Color.argb(120, Color.red(clip.textBgColorHex.toInt()), Color.green(clip.textBgColorHex.toInt()), Color.blue(clip.textBgColorHex.toInt()))
                    }
                    canvas.drawRoundRect(boxRect, 10f * refScale, 10f * refScale, softBox)
                    drawWordsWithActiveHighlight(
                        canvas, line, lineStartX, baselineY, fm, textPaint, highlightPaint,
                        clip.textHighlightColorHex.toInt(), activeWord, globalWordIdx, pillPerWord = false, refScale = refScale
                    )
                }
                CaptionStylePreset.OUTLINE_CLEAN -> {
                    canvas.drawText(line, lineStartX, baselineY, outlinePaint)
                    canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.MINIMAL_BOLD -> {
                    val shadowPaint = Paint(textPaint).apply {
                        setShadowLayer(8f * refScale, 2f * refScale, 3f * refScale, Color.argb(200, 0, 0, 0))
                    }
                    canvas.drawText(line, lineStartX, baselineY, shadowPaint)
                }
                CaptionStylePreset.LOWER_THIRD -> {
                    val barRect = RectF(boxRect.left - 8f * refScale, boxRect.top, boxRect.left + 4f * refScale, boxRect.bottom)
                    canvas.drawRoundRect(boxRect, 6f * refScale, 6f * refScale, bgPaint)
                    canvas.drawRoundRect(barRect, 3f * refScale, 3f * refScale, highlightPaint)
                    canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
            }

            globalWordIdx += line.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }
        return bmp
    }

    private fun drawWordsWithActiveHighlight(
        canvas: Canvas,
        line: String,
        startX: Float,
        baselineY: Float,
        fm: Paint.FontMetrics,
        textPaint: Paint,
        highlightPaint: Paint,
        highlightTextColor: Int,
        activeWordIndex: Int,
        startWordIndex: Int,
        pillPerWord: Boolean,
        refScale: Float
    ) {
        val tokens = line.split(" ")
        val spaceW = textPaint.measureText(" ")
        var cursorX = startX
        var wIdx = startWordIndex
        val origColor = textPaint.color
        tokens.forEach { token ->
            if (token.isNotBlank()) {
                val tw = textPaint.measureText(token)
                val isActive = wIdx == activeWordIndex
                if (isActive) {
                    if (pillPerWord) {
                        val wr = RectF(
                            cursorX - 5f * refScale,
                            baselineY + fm.ascent - 2f * refScale,
                            cursorX + tw + 5f * refScale,
                            baselineY + fm.descent + 2f * refScale
                        )
                        canvas.drawRoundRect(wr, 8f * refScale, 8f * refScale, highlightPaint)
                        textPaint.color = Color.BLACK
                    } else {
                        textPaint.color = highlightTextColor
                    }
                } else {
                    textPaint.color = origColor
                }
                canvas.drawText(token, cursorX, baselineY, textPaint)
                cursorX += tw + spaceW
                wIdx++
            } else {
                cursorX += spaceW
            }
        }
        textPaint.color = origColor
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = ArrayList<String>()
        for (paragraph in text.split('\n')) {
            val words = paragraph.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            if (words.isEmpty()) continue
            val current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                    current.clear().append(candidate)
                } else {
                    result.add(current.toString())
                    current.clear().append(word)
                }
            }
            if (current.isNotEmpty()) result.add(current.toString())
        }
        return result.ifEmpty { listOf("") }
    }
}
