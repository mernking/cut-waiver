package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.res.ResourcesCompat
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

    @Volatile
    private var appContext: Context? = null
    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun init(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext ?: context
        }
    }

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

    /**
     * Splits a raw transcript segment into caption clips honoring [wordsPerClip] (1..12),
     * distributing [segDurationMs] proportionally by word character length so every clip
     * has contiguous monotonic timestamps and accurate word-level timings.
     */
    fun splitTranscriptIntoCaptionClips(
        text: String,
        baseStartMs: Long,
        segDurationMs: Long,
        targetTrackId: String,
        wordsPerClip: Int,
        preset: CaptionStylePreset = CaptionStylePreset.KARAOKE_POP,
        textColorHex: Long = 0xFFFFFFFF,
        bgColorHex: Long = 0xB40C0C10,
        highlightColorHex: Long = 0xFFFFD600,
        outlineColorHex: Long = 0xFF000000,
        assetIdPrefix: String = "cap",
        startingIndex: Int = 1,
        fontName: String = "System Bold",
        fontFilePath: String? = null,
        textScale: Float = 1.0f,
        textAlign: TextAlignMode = TextAlignMode.CENTER,
        textIsBold: Boolean = true,
        textIsItalic: Boolean = false
    ): List<TimelineClip> {
        val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val chunkSize = wordsPerClip.coerceIn(1, 12)
        val chunks = words.chunked(chunkSize)
        val safeTotalDur = segDurationMs.coerceAtLeast(chunks.size * 220L)
        val totalChars = words.sumOf { it.length.coerceAtLeast(1) }.coerceAtLeast(1)

        var cursorMs = 0L
        return chunks.mapIndexed { idx, chunkWords ->
            val chunkChars = chunkWords.sumOf { it.length.coerceAtLeast(1) }
            val chunkDur = if (idx == chunks.lastIndex) {
                (safeTotalDur - cursorMs).coerceAtLeast(220L)
            } else {
                val remainingChunks = chunks.size - 1 - idx
                val maxAllowed = (safeTotalDur - cursorMs - remainingChunks * 220L).coerceAtLeast(220L)
                ((safeTotalDur * chunkChars) / totalChars).coerceIn(220L, maxAllowed)
            }
            val chunkText = chunkWords.joinToString(" ")
            val clipStart = baseStartMs + cursorMs
            cursorMs += chunkDur
            TimelineClip(
                id = UUID.randomUUID().toString(),
                assetId = "$assetIdPrefix-${startingIndex + idx}",
                name = chunkText.take(28),
                uriString = "",
                type = MediaType.CAPTION,
                trackId = targetTrackId,
                startTimeMs = clipStart,
                durationMs = chunkDur,
                sourceDurationMs = chunkDur,
                textContent = chunkText,
                textColorHex = textColorHex,
                textBgColorHex = bgColorHex,
                textOutlineColorHex = outlineColorHex,
                textHighlightColorHex = highlightColorHex,
                textStylePreset = preset,
                fontName = fontName,
                fontFilePath = fontFilePath,
                textScale = textScale,
                textAlign = textAlign,
                textIsBold = textIsBold,
                textIsItalic = textIsItalic,
                wordTimings = computeWordTimings(chunkText, chunkDur)
            )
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
        init(context)
        return runCatching {
            val fontsDir = File(AppStorageManager.activeDataRoot(context), "graden_fonts").apply { mkdirs() }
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
        init(context)
        val fontsDir = File(AppStorageManager.activeDataRoot(context), "graden_fonts")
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
        init(context)
        val fontsDir = File(AppStorageManager.activeDataRoot(context), "graden_fonts").apply { mkdirs() }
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

    private fun loadTypefaceFromPathOrCatalog(filePath: String?, fontName: String): Typeface? {
        if (!filePath.isNullOrBlank()) {
            typefaceCache[filePath]?.let { return it }
            BundledFontCatalog.findByPath(filePath)?.let { spec ->
                val ctx = appContext
                if (ctx != null) {
                    val loaded = runCatching { ResourcesCompat.getFont(ctx, spec.resId) }.getOrNull()
                    if (loaded != null) {
                        typefaceCache[filePath] = loaded
                        return loaded
                    }
                }
            }
            val fromDisk = runCatching {
                val f = File(filePath)
                if (f.exists()) Typeface.createFromFile(f).also { typefaceCache[filePath] = it } else null
            }.getOrNull()
            if (fromDisk != null) return fromDisk
        }
        BundledFontCatalog.findByName(fontName)?.let { spec ->
            typefaceCache[spec.uriPath]?.let { return it }
            val ctx = appContext
            if (ctx != null) {
                val loaded = runCatching { ResourcesCompat.getFont(ctx, spec.resId) }.getOrNull()
                if (loaded != null) {
                    typefaceCache[spec.uriPath] = loaded
                    return loaded
                }
            }
        }
        return null
    }

    fun loadTypefaceForUi(filePath: String?, fontName: String = "System Bold", context: Context? = null): Typeface? {
        if (context != null) init(context)
        loadTypefaceFromPathOrCatalog(filePath, fontName)?.let { return it }
        return when (fontName.lowercase()) {
            "serif", "editorial serif", "system serif" -> Typeface.SERIF
            "monospace", "typewriter", "system mono" -> Typeface.MONOSPACE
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
        loadTypefaceFromPathOrCatalog(clip.fontFilePath, clip.fontName)?.let { loaded ->
            return Typeface.create(loaded, style)
        }
        val base = when (clip.fontName.lowercase()) {
            "serif", "editorial serif", "system serif" -> Typeface.SERIF
            "monospace", "typewriter", "system mono" -> Typeface.MONOSPACE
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

        val preset = clip.textStylePreset
        val displayText = when (preset) {
            CaptionStylePreset.HORMOZI_BOLD,
            CaptionStylePreset.HORMOZI_BOX,
            CaptionStylePreset.MRBEAST_POP,
            CaptionStylePreset.SUBMAGIC_GREEN,
            CaptionStylePreset.BOUNCE_CAPTIONS,
            CaptionStylePreset.BEAST_BURST,
            CaptionStylePreset.COMIC_STROKE -> rawText.uppercase()
            else -> rawText
        }

        val refScale = min(w, h) / 720f
        val sizeBoost = when (preset) {
            CaptionStylePreset.MRBEAST_POP -> 1.18f
            CaptionStylePreset.HORMOZI_BOLD,
            CaptionStylePreset.HORMOZI_BOX -> 1.08f
            CaptionStylePreset.EDITORIAL_SERIF,
            CaptionStylePreset.SERIF_CINEMA -> 0.96f
            CaptionStylePreset.CLEAN_SUBTITLE,
            CaptionStylePreset.TYPEWRITER_DOC -> 0.90f
            else -> 1.0f
        }
        val textSizePx = (44f * refScale * clip.textScale.coerceIn(0.45f, 3.0f) * sizeBoost).coerceAtLeast(14f)
        val usesDefaultSystemFont = clip.fontFilePath.isNullOrBlank() && clip.fontName.startsWith("System", ignoreCase = true)
        val tf = when (preset) {
            CaptionStylePreset.SERIF_CINEMA -> if (usesDefaultSystemFont) Typeface.create(Typeface.SERIF, Typeface.NORMAL) else resolveTypeface(clip)
            CaptionStylePreset.EDITORIAL_SERIF -> if (usesDefaultSystemFont) Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC) else resolveTypeface(clip)
            CaptionStylePreset.TYPEWRITER_DOC -> if (usesDefaultSystemFont) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else resolveTypeface(clip)
            CaptionStylePreset.HORMOZI_BOLD,
            CaptionStylePreset.HORMOZI_BOX,
            CaptionStylePreset.MRBEAST_POP,
            CaptionStylePreset.BEAST_BURST,
            CaptionStylePreset.COMIC_STROKE,
            CaptionStylePreset.SUBMAGIC_GREEN,
            CaptionStylePreset.BOUNCE_CAPTIONS -> Typeface.create(resolveTypeface(clip), Typeface.BOLD)
            else -> resolveTypeface(clip)
        }

        val hasTextFill = Color.alpha(clip.textColorHex.toInt()) > 0
        val hasOutline = Color.alpha(clip.textOutlineColorHex.toInt()) > 0
        val hasBg = Color.alpha(clip.textBgColorHex.toInt()) > 0
        val hasHighlight = Color.alpha(clip.textHighlightColorHex.toInt()) > 0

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
            strokeCap = Paint.Cap.ROUND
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
        val lines = wrapTextLines(displayText, textPaint, maxLineW)
        val fm = textPaint.fontMetrics
        val lineH = (fm.descent - fm.ascent) * 1.24f
        val padH = textSizePx * 0.42f
        val padV = textSizePx * 0.24f
        val totalBlockH = lines.size * lineH + padV * 2f
        val blockCenterY = h * 0.5f
        val startTop = blockCenterY - totalBlockH * 0.5f

        val activeWord = when (preset) {
            CaptionStylePreset.KARAOKE_POP,
            CaptionStylePreset.PILL_HIGHLIGHT,
            CaptionStylePreset.HORMOZI_BOLD,
            CaptionStylePreset.HORMOZI_BOX,
            CaptionStylePreset.MRBEAST_POP,
            CaptionStylePreset.NEON_GLOW,
            CaptionStylePreset.SUBMAGIC_GREEN,
            CaptionStylePreset.HIGHLIGHT_MARKER,
            CaptionStylePreset.SPLIT_COLOR,
            CaptionStylePreset.BOUNCE_CAPTIONS,
            CaptionStylePreset.IMAN_CARD,
            CaptionStylePreset.BEAST_BURST,
            CaptionStylePreset.OPENMOTION_CALLOUT -> activeWordIndex(clip, localMs)
            else -> -1
        }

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

            when (preset) {
                CaptionStylePreset.NONE -> {
                    if (hasBg) canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    if (hasOutline) canvas.drawText(line, lineStartX, baselineY, outlinePaint)
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.YOUTUBE_CLASSIC -> {
                    if (hasBg) canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    if (hasOutline) canvas.drawText(line, lineStartX, baselineY, outlinePaint)
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.PILL_HIGHLIGHT -> {
                    if (hasBg) canvas.drawRoundRect(boxRect, boxRect.height() * 0.48f, boxRect.height() * 0.48f, bgPaint)
                    drawWordsWithActiveHighlight(
                        canvas, line, lineStartX, baselineY, fm, textPaint,
                        if (hasHighlight) highlightPaint else null,
                        if (hasHighlight) clip.textHighlightColorHex.toInt() else clip.textColorHex.toInt(),
                        activeWord, globalWordIdx, pillPerWord = hasHighlight, refScale = refScale
                    )
                }
                CaptionStylePreset.KARAOKE_POP -> {
                    if (hasBg) {
                        val softBox = Paint(bgPaint).apply {
                            color = Color.argb(
                                (Color.alpha(clip.textBgColorHex.toInt()) * 120 / 255).coerceIn(1, 255),
                                Color.red(clip.textBgColorHex.toInt()),
                                Color.green(clip.textBgColorHex.toInt()),
                                Color.blue(clip.textBgColorHex.toInt())
                            )
                        }
                        canvas.drawRoundRect(boxRect, 10f * refScale, 10f * refScale, softBox)
                    }
                    drawWordsWithActiveHighlight(
                        canvas, line, lineStartX, baselineY, fm, textPaint,
                        if (hasHighlight) highlightPaint else null,
                        if (hasHighlight) clip.textHighlightColorHex.toInt() else clip.textColorHex.toInt(),
                        activeWord, globalWordIdx, pillPerWord = false, refScale = refScale
                    )
                }
                CaptionStylePreset.OUTLINE_CLEAN -> {
                    if (hasBg) canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    if (hasOutline) canvas.drawText(line, lineStartX, baselineY, outlinePaint)
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.MINIMAL_BOLD -> {
                    if (hasBg && clip.textBgColorHex != 0xB40C0C10L) {
                        canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    }
                    if (hasTextFill) {
                        val shadowPaint = Paint(textPaint).apply {
                            setShadowLayer(8f * refScale, 2f * refScale, 3f * refScale, Color.argb(200, 0, 0, 0))
                        }
                        canvas.drawText(line, lineStartX, baselineY, shadowPaint)
                    }
                }
                CaptionStylePreset.LOWER_THIRD -> {
                    val barRect = RectF(boxRect.left - 8f * refScale, boxRect.top, boxRect.left + 4f * refScale, boxRect.bottom)
                    if (hasBg) canvas.drawRoundRect(boxRect, 6f * refScale, 6f * refScale, bgPaint)
                    if (hasHighlight) canvas.drawRoundRect(barRect, 3f * refScale, 3f * refScale, highlightPaint)
                    if (hasOutline) canvas.drawText(line, lineStartX, baselineY, outlinePaint)
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.HORMOZI_BOLD -> {
                    val heavyStroke = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(7.5f * refScale * clip.textScale, 4f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    val shadow = heavyStroke?.let {
                        Paint(it).apply { color = Color.argb(180, 0, 0, 0) }
                    }
                    if (shadow != null) {
                        canvas.drawText(line, lineStartX + 3f * refScale, baselineY + 4f * refScale, shadow)
                    }
                    drawWordsStyled(
                        canvas, line, lineStartX, baselineY, fm, textPaint, heavyStroke,
                        activeWord, globalWordIdx, refScale
                    ) { _, isActive, p, sp ->
                        sp?.let { p_ -> p_.color = clip.textOutlineColorHex.toInt() }
                        p.color = if (isActive && hasHighlight) {
                            if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(255, 224, 0) else clip.textHighlightColorHex.toInt()
                        } else {
                            clip.textColorHex.toInt()
                        }
                    }
                }
                CaptionStylePreset.HORMOZI_BOX -> {
                    val heavyStroke = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(5f * refScale * clip.textScale, 3f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    val boxFill = if (hasHighlight) Paint(highlightPaint).apply {
                        color = clip.textHighlightColorHex.toInt()
                    } else null
                    drawWordsWithActiveBox(
                        canvas, line, lineStartX, baselineY, fm, textPaint, heavyStroke, boxFill,
                        activeWord, globalWordIdx, refScale,
                        activeTextColor = if (hasHighlight) Color.BLACK else clip.textColorHex.toInt(),
                        boxRadius = 10f * refScale
                    )
                }
                CaptionStylePreset.MRBEAST_POP -> {
                    val thickOutline = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(9.5f * refScale * clip.textScale, 5f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    val actCol = if (hasHighlight) {
                        if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(0, 240, 255) else clip.textHighlightColorHex.toInt()
                    } else clip.textColorHex.toInt()
                    drawWordsBounce(
                        canvas, line, lineStartX, baselineY, fm, textPaint, thickOutline,
                        activeWord, globalWordIdx, refScale,
                        activeColor = actCol, scaleActive = 1.14f
                    )
                }
                CaptionStylePreset.NEON_GLOW -> {
                    val glowColor = if (hasHighlight && Color.alpha(clip.textHighlightColorHex.toInt()) > 100) {
                        clip.textHighlightColorHex.toInt()
                    } else if (hasHighlight) Color.rgb(0, 245, 255) else clip.textColorHex.toInt()
                    val glowPaint = Paint(textPaint).apply {
                        color = glowColor
                        setShadowLayer(18f * refScale, 0f, 0f, glowColor)
                    }
                    val baseShadow = Paint(textPaint).apply {
                        color = clip.textColorHex.toInt()
                        if (hasHighlight) {
                            setShadowLayer(10f * refScale, 0f, 0f, Color.argb(170, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor)))
                        }
                    }
                    val tokens = line.split(" ")
                    val spaceW = textPaint.measureText(" ")
                    var cx = lineStartX
                    var wi = globalWordIdx
                    tokens.forEach { tok ->
                        if (tok.isNotBlank()) {
                            val isAct = wi == activeWord && hasHighlight
                            val p = if (isAct) glowPaint else baseShadow
                            if (Color.alpha(p.color) > 0) canvas.drawText(tok, cx, baselineY, p)
                            if (isAct && hasTextFill) canvas.drawText(tok, cx, baselineY, Paint(textPaint).apply { color = Color.WHITE })
                            cx += textPaint.measureText(tok) + spaceW
                            wi++
                        } else cx += spaceW
                    }
                }
                CaptionStylePreset.TYPEWRITER_DOC -> {
                    if (hasBg) {
                        val docBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (clip.textBgColorHex == 0xB40C0C10L) Color.argb(215, 16, 18, 22) else clip.textBgColorHex.toInt()
                        }
                        canvas.drawRoundRect(boxRect, 4f * refScale, 4f * refScale, docBg)
                    }
                    if (hasHighlight) {
                        val accentRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (clip.textHighlightColorHex == 0xFFFF9100L) Color.argb(180, 255, 255, 255) else clip.textHighlightColorHex.toInt()
                        }
                        canvas.drawRect(boxRect.left, boxRect.bottom - 2.5f * refScale, boxRect.right, boxRect.bottom, accentRule)
                    }
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.ALI_MINIMAL -> {
                    if (hasBg) {
                        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (clip.textBgColorHex == 0xB40C0C10L) Color.argb(238, 248, 249, 251) else clip.textBgColorHex.toInt()
                            setShadowLayer(10f * refScale, 0f, 3f * refScale, Color.argb(90, 0, 0, 0))
                        }
                        canvas.drawRoundRect(boxRect, boxRect.height() * 0.42f, boxRect.height() * 0.42f, cardPaint)
                    }
                    if (hasTextFill) {
                        val darkText = Paint(textPaint).apply {
                            color = if (clip.textColorHex == 0xFFFFFFFFL && hasBg) Color.rgb(20, 22, 26) else clip.textColorHex.toInt()
                        }
                        canvas.drawText(line, lineStartX, baselineY, darkText)
                    }
                }
                CaptionStylePreset.GRADIENT_PILL -> {
                    if (hasBg) {
                        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = LinearGradient(
                                boxRect.left, boxRect.top, boxRect.right, boxRect.bottom,
                                intArrayOf(Color.rgb(255, 75, 110), Color.rgb(138, 43, 226)),
                                null,
                                Shader.TileMode.CLAMP
                            )
                        }
                        canvas.drawRoundRect(boxRect, boxRect.height() * 0.5f, boxRect.height() * 0.5f, gradPaint)
                    }
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.COMIC_STROKE -> {
                    val rim = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(8f * refScale * clip.textScale, 4.5f)
                        color = if (clip.textOutlineColorHex == 0xFF000000L) Color.rgb(12, 12, 18) else clip.textOutlineColorHex.toInt()
                    } else null
                    val offsetFill = Paint(textPaint).apply {
                        color = if (hasHighlight) {
                            if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(255, 72, 128) else clip.textHighlightColorHex.toInt()
                        } else clip.textColorHex.toInt()
                    }
                    rim?.let { canvas.drawText(line, lineStartX + 4.5f * refScale, baselineY + 5f * refScale, it) }
                    if (hasHighlight) canvas.drawText(line, lineStartX + 4.5f * refScale, baselineY + 5f * refScale, offsetFill)
                    rim?.let { canvas.drawText(line, lineStartX, baselineY, it) }
                    if (hasTextFill) {
                        val fillCol = if (clip.textColorHex == 0xFFFFFFFFL) Color.rgb(255, 232, 64) else clip.textColorHex.toInt()
                        canvas.drawText(line, lineStartX, baselineY, Paint(textPaint).apply { color = fillCol })
                    }
                }
                CaptionStylePreset.SERIF_CINEMA -> {
                    val cinemaPaint = Paint(textPaint).apply {
                        letterSpacing = 0.08f
                        color = if (clip.textColorHex == 0xFFFFFFFFL) Color.rgb(245, 240, 228) else clip.textColorHex.toInt()
                        setShadowLayer(10f * refScale, 0f, 2f * refScale, Color.argb(210, 0, 0, 0))
                    }
                    val adjustedX = when (clip.textAlign) {
                        TextAlignMode.LEFT -> w * 0.09f
                        TextAlignMode.CENTER -> (w - cinemaPaint.measureText(line)) * 0.5f
                        TextAlignMode.RIGHT -> w * 0.91f - cinemaPaint.measureText(line)
                    }
                    if (hasTextFill) canvas.drawText(line, adjustedX, baselineY, cinemaPaint)
                }
                CaptionStylePreset.SUBMAGIC_GREEN -> {
                    val heavyStroke = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(6f * refScale * clip.textScale, 3.5f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    val emeraldBox = if (hasHighlight) Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(16, 224, 118) else clip.textHighlightColorHex.toInt()
                    } else null
                    drawWordsWithActiveBox(
                        canvas, line, lineStartX, baselineY, fm, textPaint, heavyStroke, emeraldBox,
                        activeWord, globalWordIdx, refScale,
                        activeTextColor = if (hasHighlight) Color.rgb(8, 24, 14) else clip.textColorHex.toInt(),
                        boxRadius = 9f * refScale
                    )
                }
                CaptionStylePreset.RETRO_VHS -> {
                    val cyanShift = Paint(textPaint).apply { color = Color.argb(210, 0, 245, 255) }
                    val magShift = Paint(textPaint).apply { color = Color.argb(210, 255, 0, 140) }
                    val d = 3.2f * refScale
                    canvas.drawText(line, lineStartX - d, baselineY, cyanShift)
                    canvas.drawText(line, lineStartX + d, baselineY, magShift)
                    if (hasTextFill) canvas.drawText(line, lineStartX, baselineY, textPaint)
                }
                CaptionStylePreset.HIGHLIGHT_MARKER -> {
                    val markerPaint = if (hasHighlight) Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (clip.textHighlightColorHex == 0xFFFF9100L) Color.argb(235, 255, 234, 40) else clip.textHighlightColorHex.toInt()
                    } else null
                    drawWordsWithActiveBox(
                        canvas, line, lineStartX, baselineY, fm, textPaint, null, markerPaint,
                        activeWord, globalWordIdx, refScale,
                        activeTextColor = if (hasHighlight) Color.rgb(16, 16, 18) else clip.textColorHex.toInt(),
                        boxRadius = 4f * refScale
                    )
                }
                CaptionStylePreset.CLEAN_SUBTITLE -> {
                    if (hasBg && clip.textBgColorHex != 0xB40C0C10L) {
                        canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, bgPaint)
                    }
                    if (hasTextFill) {
                        val softShadow = Paint(textPaint).apply {
                            color = if (clip.textColorHex == 0xFFFFFFFFL) Color.rgb(248, 248, 248) else clip.textColorHex.toInt()
                            setShadowLayer(7f * refScale, 1f * refScale, 2.5f * refScale, Color.argb(225, 0, 0, 0))
                        }
                        canvas.drawText(line, lineStartX, baselineY, softShadow)
                    }
                }
                CaptionStylePreset.SPLIT_COLOR -> {
                    val stroke = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(4.5f * refScale * clip.textScale, 2.5f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    drawWordsStyled(
                        canvas, line, lineStartX, baselineY, fm, textPaint, stroke,
                        activeWord, globalWordIdx, refScale
                    ) { wordIdx, isActive, p, sp ->
                        sp?.color = clip.textOutlineColorHex.toInt()
                        p.color = when {
                            isActive && hasHighlight -> if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(255, 196, 0) else clip.textHighlightColorHex.toInt()
                            wordIdx % 2 == 0 -> clip.textColorHex.toInt()
                            else -> Color.rgb(255, 214, 102)
                        }
                    }
                }
                CaptionStylePreset.BOUNCE_CAPTIONS -> {
                    val rim = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(7.5f * refScale * clip.textScale, 4f)
                        color = clip.textOutlineColorHex.toInt()
                    } else null
                    drawWordsBounce(
                        canvas, line, lineStartX, baselineY, fm, textPaint, rim,
                        activeWord, globalWordIdx, refScale,
                        activeColor = if (hasHighlight) clip.textHighlightColorHex.toInt().let {
                            if (Color.alpha(it) < 200) Color.rgb(255, 214, 0) else it
                        } else clip.textColorHex.toInt(),
                        scaleActive = 1.20f
                    )
                }
                CaptionStylePreset.EDITORIAL_SERIF -> {
                    if (hasBg) {
                        val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (clip.textBgColorHex == 0xB40C0C10L) Color.argb(185, 12, 12, 16) else clip.textBgColorHex.toInt()
                        }
                        canvas.drawRect(boxRect, panel)
                    }
                    if (hasHighlight) {
                        val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(230, 196, 130) else clip.textHighlightColorHex.toInt()
                        }
                        canvas.drawRect(boxRect.left, boxRect.top, boxRect.right, boxRect.top + 2f * refScale, hairline)
                        canvas.drawRect(boxRect.left, boxRect.bottom - 2f * refScale, boxRect.right, boxRect.bottom, hairline)
                    }
                    if (hasTextFill) {
                        val editorialText = Paint(textPaint).apply {
                            color = if (clip.textColorHex == 0xFFFFFFFFL) Color.rgb(250, 245, 236) else clip.textColorHex.toInt()
                        }
                        canvas.drawText(line, lineStartX, baselineY, editorialText)
                    }
                }
                CaptionStylePreset.IMAN_CARD -> {
                    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (clip.textBgColorHex == 0xB40C0C10L) Color.argb(226, 16, 18, 24) else clip.textBgColorHex.toInt()
                        setShadowLayer(12f * refScale, 0f, 4f * refScale, Color.argb(140, 0, 0, 0))
                    }
                    val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 1.6f * refScale
                        color = Color.argb(90, 255, 255, 255)
                    }
                    canvas.drawRoundRect(boxRect, 14f * refScale, 14f * refScale, cardPaint)
                    canvas.drawRoundRect(boxRect, 14f * refScale, 14f * refScale, cardBorder)
                    drawWordsStyled(
                        canvas, line, lineStartX, baselineY, fm, textPaint, null,
                        activeWord, globalWordIdx, refScale
                    ) { _, isActive, p, _ ->
                        p.color = if (isActive && hasHighlight) clip.textHighlightColorHex.toInt() else clip.textColorHex.toInt()
                    }
                }
                CaptionStylePreset.BEAST_BURST -> {
                    val thickOutline = if (hasOutline) Paint(outlinePaint).apply {
                        strokeWidth = max(10.5f * refScale * clip.textScale, 5.5f)
                        color = Color.BLACK
                    } else null
                    val popCol = if (clip.textHighlightColorHex == 0xFFFF9100L) Color.rgb(255, 230, 0) else clip.textHighlightColorHex.toInt()
                    drawWordsBounce(
                        canvas, line, lineStartX, baselineY, fm, textPaint, thickOutline,
                        activeWord, globalWordIdx, refScale,
                        activeColor = popCol, scaleActive = 1.24f
                    )
                }
                CaptionStylePreset.OPENMOTION_CALLOUT -> {
                    val glass = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.argb(210, 12, 14, 19)
                    }
                    val accentRule = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (hasHighlight) clip.textHighlightColorHex.toInt() else Color.rgb(255, 145, 0)
                        setShadowLayer(10f * refScale, 0f, 0f, Color.argb(180, 255, 145, 0))
                    }
                    canvas.drawRoundRect(boxRect, 8f * refScale, 8f * refScale, glass)
                    canvas.drawRoundRect(
                        RectF(boxRect.left, boxRect.top + 4f * refScale, boxRect.left + 4.5f * refScale, boxRect.bottom - 4f * refScale),
                        2f * refScale, 2f * refScale, accentRule
                    )
                    drawWordsStyled(
                        canvas, line, lineStartX, baselineY, fm, textPaint, null,
                        activeWord, globalWordIdx, refScale
                    ) { _, isActive, p, _ ->
                        p.color = if (isActive && hasHighlight) clip.textHighlightColorHex.toInt() else clip.textColorHex.toInt()
                    }
                }
            }

            globalWordIdx += line.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }
        return bmp
    }

    private fun drawWordsStyled(
        canvas: Canvas,
        line: String,
        startX: Float,
        baselineY: Float,
        fm: Paint.FontMetrics,
        textPaint: Paint,
        strokePaint: Paint?,
        activeWordIndex: Int,
        startWordIndex: Int,
        refScale: Float,
        styleWord: (wordIdx: Int, isActive: Boolean, fill: Paint, stroke: Paint?) -> Unit
    ) {
        val tokens = line.split(" ")
        val spaceW = textPaint.measureText(" ")
        var cursorX = startX
        var wIdx = startWordIndex
        val origColor = textPaint.color
        tokens.forEach { token ->
            if (token.isNotBlank()) {
                styleWord(wIdx, wIdx == activeWordIndex, textPaint, strokePaint)
                strokePaint?.let { canvas.drawText(token, cursorX, baselineY, it) }
                canvas.drawText(token, cursorX, baselineY, textPaint)
                cursorX += textPaint.measureText(token) + spaceW
                wIdx++
            } else {
                cursorX += spaceW
            }
        }
        textPaint.color = origColor
    }

    private fun drawWordsWithActiveBox(
        canvas: Canvas,
        line: String,
        startX: Float,
        baselineY: Float,
        fm: Paint.FontMetrics,
        textPaint: Paint,
        strokePaint: Paint?,
        boxPaint: Paint?,
        activeWordIndex: Int,
        startWordIndex: Int,
        refScale: Float,
        activeTextColor: Int,
        boxRadius: Float
    ) {
        val tokens = line.split(" ")
        val spaceW = textPaint.measureText(" ")
        var cursorX = startX
        var wIdx = startWordIndex
        val origColor = textPaint.color
        val hasFill = Color.alpha(origColor) > 0
        tokens.forEach { token ->
            if (token.isNotBlank()) {
                val tw = textPaint.measureText(token)
                val isActive = wIdx == activeWordIndex
                if (isActive && boxPaint != null) {
                    val wr = RectF(
                        cursorX - 6f * refScale,
                        baselineY + fm.ascent - 2.5f * refScale,
                        cursorX + tw + 6f * refScale,
                        baselineY + fm.descent + 2.5f * refScale
                    )
                    canvas.drawRoundRect(wr, boxRadius, boxRadius, boxPaint)
                    textPaint.color = activeTextColor
                } else {
                    textPaint.color = origColor
                    strokePaint?.let { canvas.drawText(token, cursorX, baselineY, it) }
                }
                if (hasFill || (isActive && boxPaint != null)) {
                    canvas.drawText(token, cursorX, baselineY, textPaint)
                }
                cursorX += tw + spaceW
                wIdx++
            } else {
                cursorX += spaceW
            }
        }
        textPaint.color = origColor
    }

    private fun drawWordsBounce(
        canvas: Canvas,
        line: String,
        startX: Float,
        baselineY: Float,
        fm: Paint.FontMetrics,
        textPaint: Paint,
        strokePaint: Paint?,
        activeWordIndex: Int,
        startWordIndex: Int,
        refScale: Float,
        activeColor: Int,
        scaleActive: Float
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
                    canvas.save()
                    val pivotX = cursorX + tw * 0.5f
                    val pivotY = baselineY + (fm.ascent + fm.descent) * 0.5f
                    canvas.translate(0f, -4f * refScale)
                    canvas.scale(scaleActive, scaleActive, pivotX, pivotY)
                    textPaint.color = activeColor
                    strokePaint?.let { canvas.drawText(token, cursorX, baselineY, it) }
                    if (Color.alpha(textPaint.color) > 0) canvas.drawText(token, cursorX, baselineY, textPaint)
                    canvas.restore()
                } else {
                    textPaint.color = origColor
                    strokePaint?.let { canvas.drawText(token, cursorX, baselineY, it) }
                    if (Color.alpha(textPaint.color) > 0) canvas.drawText(token, cursorX, baselineY, textPaint)
                }
                cursorX += tw + spaceW
                wIdx++
            } else {
                cursorX += spaceW
            }
        }
        textPaint.color = origColor
    }

    private fun drawWordsWithActiveHighlight(
        canvas: Canvas,
        line: String,
        startX: Float,
        baselineY: Float,
        fm: Paint.FontMetrics,
        textPaint: Paint,
        highlightPaint: Paint?,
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
                    if (pillPerWord && highlightPaint != null) {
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
                if (Color.alpha(textPaint.color) > 0) {
                    canvas.drawText(token, cursorX, baselineY, textPaint)
                }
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
