package com.example.render.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.opengl.GLES11Ext
import android.opengl.GLES20
import com.example.engine.GifCodec
import com.example.engine.OnnxSpeechAndMaskEngine
import com.example.engine.ShapeAndMaskEngine
import com.example.engine.SrtParserAndFontEngine
import com.example.model.ClipMask
import com.example.model.ClipShapeSpec
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.GLTransitionType
import com.example.model.MaskScope
import com.example.model.MaskType
import com.example.model.MediaType
import com.example.render.FxPass
import com.example.render.LayerDraw
import com.example.render.TransitionRole
import com.example.render.gl.EglCore
import com.example.render.gl.GlUtil
import com.example.render.gl.ShaderLib
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Draws one timeline frame from the original media into whatever framebuffer is current.
 *
 * The draw order mirrors the paused preview: each layer is processed at its own source
 * resolution (grade, FX, masks), then placed on the project canvas with its transform, then
 * composited bottom-to-top. Transitions render both sides and blend with the same GLSL the
 * preview uses.
 *
 * Every method runs on the export GL thread. No allocation happens per frame except matte arrays
 * when a mask is present and caption rasterisation, which is inherently per-frame text.
 */
class Compositor(
    private val context: Context,
    private val egl: EglCore,
    private val canvasW: Int,
    private val canvasH: Int,
    private val outW: Int,
    private val outH: Int
) {
    private val drawProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.DRAW_FRAGMENT)
    private val premultDrawProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.PREMULTIPLIED_DRAW_FRAGMENT)
    private val oesProgram = GlUtil.link(ShaderLib.OES_VERTEX, ShaderLib.OES_DRAW_FRAGMENT)
    private val blitProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.SIMPLE_BLIT_FRAGMENT)
    private val gradeProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.COLOR_GRADE_FRAGMENT)
    private val fxProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.VISUAL_FX_FRAGMENT)
    private val cutoutProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ALPHA_CUTOUT_FRAGMENT)
    private val isolateProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ISOLATE_MASK_FRAGMENT)
    private val blendProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.BLEND_COMPOSITE_FRAGMENT)
    private val matteProgram = GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.MATTE_COMPOSITE_FRAGMENT)
    private val transitionPrograms = HashMap<GLTransitionType, Int>()

    private val accum = Target(canvasW, canvasH)
    private val canvasA = Target(canvasW, canvasH)
    private val canvasB = Target(canvasW, canvasH)
    private val transTarget = Target(canvasW, canvasH)
    private val fromTarget = Target(canvasW, canvasH)
    private val toTarget = Target(canvasW, canvasH)

    private val sources = HashMap<String, SourceEntry>()
    private val images = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size > MAX_CACHED_IMAGES) {
                eldest?.value?.takeIf { !it.isRecycled }?.let { runCatching { it.recycle() } }
                return true
            }
            return false
        }
    }
    private val animatedGifs = HashMap<String, GifCodec.DecodedGif>()
    private val gifLastFrameIndex = HashMap<String, Int>()
    private val imageTextures = object : LinkedHashMap<String, Int>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?): Boolean {
            if (size > MAX_IMAGE_TEXTURES) {
                eldest?.value?.let { GlUtil.deleteTexture(it) }
                return true
            }
            return false
        }
    }
    private val procTargets = object : LinkedHashMap<String, Target>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Target>?): Boolean {
            if (size > MAX_PROC_TARGETS) {
                eldest?.value?.release()
                return true
            }
            return false
        }
    }
    private val overlayCache = object : LinkedHashMap<String, Pair<Long, Bitmap>>(24, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, Bitmap>>?): Boolean {
            if (size > MAX_OVERLAY_CACHE) {
                eldest?.value?.second?.takeIf { !it.isRecycled }?.let { runCatching { it.recycle() } }
                return true
            }
            return false
        }
    }

    private var frameIndex = 0L

    private class Target(val width: Int, val height: Int) {
        val texture: Int = GlUtil.createTexture2D(width, height)
        val fbo: Int = GlUtil.createFbo(texture)

        fun release() {
            GlUtil.deleteFbo(fbo)
            GlUtil.deleteTexture(texture)
        }
    }

    private class SourceEntry(val source: VideoSource, var lastFrame: Long)

    /** Renders [layers] bottom-to-top into the current framebuffer, letterboxed to [outW]×[outH]. */
    fun render(layers: List<LayerDraw>, timelineMs: Long) {
        frameIndex++
        clearTarget(accum)
        var i = 0
        while (i < layers.size) {
            val layer = layers[i]
            val transition = layer.transition
            if (transition != null && transition.role == TransitionRole.FROM) {
                val partner = layers.getOrNull(i + 1)?.takeIf {
                    it.transition?.pairId == transition.pairId && it.transition.role == TransitionRole.TO
                }
                if (partner != null) {
                    drawLayerInto(partner, toTarget)
                    drawLayerInto(layer, fromTarget)
                    runTransition(layer, transition.type, progress = transition.progress)
                    blend(transTarget.texture, accum, 1f)
                    i += 2
                    continue
                } else {
                    drawLayerInto(layer, fromTarget)
                    if (layer.order == 0) clearSolidBlack(toTarget) else clearTarget(toTarget)
                    runTransition(layer, transition.type, progress = transition.progress)
                    blend(transTarget.texture, accum, 1f)
                    i++
                    continue
                }
            } else if (transition != null && transition.role == TransitionRole.TO) {
                if (layer.order == 0) clearSolidBlack(fromTarget) else clearTarget(fromTarget)
                drawLayerInto(layer, toTarget)
                runTransition(layer, transition.type, progress = transition.progress)
                blend(transTarget.texture, accum, 1f)
                i++
                continue
            }
            if (layer.isAdjustmentLayer) {
                applyAdjustmentLayer(layer)
                i++
                continue
            }
            var texture = renderLayer(layer)
            if (texture != 0 && layer.linkedMatteTrackId != null) {
                val matteLayer = layers.firstOrNull { it.trackId == layer.linkedMatteTrackId }
                if (matteLayer != null) {
                    val matteTex = renderLayer(matteLayer)
                    if (matteTex != 0) {
                        clearTarget(canvasB)
                        runMatteCompositePass(texture, matteTex, layer.matteMode.shaderCode, canvasB, canvasW, canvasH)
                        texture = canvasB.texture
                    }
                }
            }
            if (texture != 0) {
                if (layer.blendMode == com.example.model.BlendMode.NORMAL) {
                    blend(texture, accum, 1f)
                } else {
                    blendWithMode(texture, accum, layer.blendMode.shaderCode, layer.opacity)
                }
            }
            i++
        }

        present()
        cleanupSources()
    }

    /** Composites [layers] at [timelineMs] onto the encoder surface bound to the EGL context. */
    fun presentToSurface(layers: List<LayerDraw>, timelineMs: Long) {
        render(layers, timelineMs)
    }

    /** Blits a pre-rendered full-frame [bitmap] (e.g. 3D active camera world render) letterboxed to [outW]×[outH]. */
    fun renderBitmapFrame(bitmap: Bitmap) {
        val tex = imageTexture("__export_world_3d__", bitmap)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        val scale = min(outW.toFloat() / bitmap.width.coerceAtLeast(1), outH.toFloat() / bitmap.height.coerceAtLeast(1))
        val vw = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val vh = (bitmap.height * scale).toInt().coerceAtLeast(1)
        GLES20.glViewport((outW - vw) / 2, (outH - vh) / 2, vw, vh)
        useProgram(blitProgram)
        bind(tex, 0, "uTex")
        // Android Bitmap row 0 is top; GL texture V=0 is bottom, so flip V for upright export.
        GlUtil.drawQuad(blitProgram, floatArrayOf(
            -1f, -1f, 0f, 1f,
             1f, -1f, 1f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f
        ))
    }

    /** Reads the current [outW]×[outH] default framebuffer into a top-row-first ARGB pixel array. */
    fun readOutputArgbPixels(): IntArray {
        val buf = ByteBuffer.allocateDirect(outW * outH * 4).order(ByteOrder.nativeOrder())
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glReadPixels(0, 0, outW, outH, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        buf.rewind()
        val out = IntArray(outW * outH)
        val row = ByteArray(outW * 4)
        for (y in 0 until outH) {
            buf.get(row)
            val dstRow = (outH - 1 - y) * outW
            for (x in 0 until outW) {
                val i = x * 4
                val r = row[i].toInt() and 0xFF
                val g = row[i + 1].toInt() and 0xFF
                val b = row[i + 2].toInt() and 0xFF
                val a = row[i + 3].toInt() and 0xFF
                out[dstRow + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    // ------------------------------------------------------------------ layer pipeline

    /** Source-space processing, then placement on the canvas. Returns the canvas texture id. */
    private fun renderLayer(layer: LayerDraw): Int {
        val processed = processedSource(layer)
        if (processed.texture == 0) return 0
        // The quad is sized from the texture's display aspect: a 90/270 sample is rotated into place.
        val displayedW = processed.displayWidth.coerceAtLeast(1)
        val displayedH = processed.displayHeight.coerceAtLeast(1)
        val transform = layer.transform.clampedCrop()
        val uMin = transform.cropLeft
        val vMin = transform.cropTop
        val uMax = 1f - transform.cropRight
        val vMax = 1f - transform.cropBottom
        val croppedW = (displayedW * (uMax - uMin)).coerceAtLeast(1f)
        val croppedH = (displayedH * (vMax - vMin)).coerceAtLeast(1f)
        // Always fit using the UNCROPPED frame so cropping slices away edges without zooming,
        // keeping masks and transform offsets locked to the exact same source pixels.
        val fit = min(canvasW.toFloat() / displayedW, canvasH.toFloat() / displayedH)
        val totalScale = fit * transform.scale
        val quadW = croppedW * totalScale
        val quadH = croppedH * totalScale
        val totalRotDeg = transform.rotationDeg + processed.rotationDeg
        val rotRad = Math.toRadians(totalRotDeg.toDouble())
        val localOffX = ((uMin + uMax - 1f) * 0.5f) * displayedW * totalScale
        val localOffY = ((vMin + vMax - 1f) * 0.5f) * displayedH * totalScale
        val cosR = cos(rotRad).toFloat()
        val sinR = sin(rotRad).toFloat()
        val cx = canvasW * (0.5f + transform.offsetX) + (localOffX * cosR - localOffY * sinR)
        val cy = canvasH * (0.5f + transform.offsetY) + (localOffX * sinR + localOffY * cosR)
        val flipV = layer.media.mediaType == MediaType.VIDEO
        val rawVertices = quadVertices(
            halfW = quadW / 2f,
            halfH = quadH / 2f,
            centerX = cx,
            centerY = cy,
            rotationDeg = totalRotDeg,
            // Bitmap textures have v=0 at the image top; OES/FBO textures have v=0 at the
            // image bottom. Pass flipV=true for video layers so ndcY=+1 (top) samples v=1 (top).
            flipV = flipV,
            uMin = uMin,
            vMin = vMin,
            uMax = uMax,
            vMax = vMax
        )
        val vertices = applyCornerPinToVertices(rawVertices, layer.cornerPin, flipV)
        val cropV0 = if (flipV) 1f - vMax else vMin
        val cropV1 = if (flipV) 1f - vMin else vMax
        val target = canvasA
        clearTarget(target)
        if (processed.fromOes) {
            drawTexture2D(
                texture = processed.texture,
                target = target,
                vertices = vertices,
                alpha = transform.opacity,
                premultiply = !processed.premultiplied,
                cornerRadius = transform.cropCornerRadius,
                cropRect = floatArrayOf(uMin, cropV0, uMax, cropV1),
                quadW = quadW,
                quadH = quadH
            )
        } else if (processed.oes) {
            drawOes(
                processed.texture, target, vertices,
                texMatrix = sourceFor(layer.clipId)?.texMatrix,
                alpha = transform.opacity,
                cornerRadius = transform.cropCornerRadius,
                cropRect = floatArrayOf(uMin, cropV0, uMax, cropV1),
                quadW = quadW,
                quadH = quadH
            )
        } else {
            drawTexture2D(
                texture = processed.texture,
                target = target,
                vertices = vertices,
                alpha = transform.opacity,
                premultiply = !processed.premultiplied,
                cornerRadius = transform.cropCornerRadius,
                cropRect = floatArrayOf(uMin, cropV0, uMax, cropV1),
                quadW = quadW,
                quadH = quadH
            )
        }
        return target.texture
    }

    private fun drawLayerInto(layer: LayerDraw, target: Target) {
        val texture = renderLayer(layer)
        clearTarget(target)
        if (texture != 0) blit(texture, target)
    }

    /** Draws the clip (with FX, grade and masks) into a source-resolution target. */
    private fun processedSource(layer: LayerDraw): Processed {
        val source = when {
            layer.media.mediaType == MediaType.VIDEO -> {
                val entry = videoSource(layer)
                entry.source.advance(layer.sourceTimeMs * 1000L)
                if (!entry.source.latch()) return Processed(0, 1, 1, 0f)
                entry.lastFrame = frameIndex
                val residualRot = resolveResidualVideoRotation(
                    entry.source.rotationDeg,
                    entry.source.texMatrix
                )
                Processed(
                    texture = entry.source.oes,
                    rawWidth = entry.source.width.coerceAtLeast(1),
                    rawHeight = entry.source.height.coerceAtLeast(1),
                    rotationDeg = residualRot,
                    oes = true
                )
            }
            layer.media.isOverlay -> {
                val bmp = overlayBitmap(layer) ?: return Processed(0, 1, 1, 0f)
                Processed(imageTexture("overlay:${layer.clipId}", bmp), bmp.width, bmp.height, 0f)
            }
            else -> {
                val bmp = imageBitmap(layer) ?: return Processed(0, 1, 1, 0f)
                Processed(imageTexture("image:${layer.clipId}", bmp), bmp.width, bmp.height, 0f)
            }
        }
        if (source.texture == 0) return source

        // Nothing to shade and texture is already upright: draw straight onto the canvas.
        if (layer.fx.isEmpty() && layer.grade.isNeutral && layer.masks.isEmpty() &&
            source.rotationDeg == 0f && layer.transform.cropCornerRadius <= 0.001f
        ) {
            return source
        }

        // Shade in upright display orientation at canvas-capped resolution so FX, masks, and crop UVs
        // align identically with the preview regardless of coded sensor rotation.
        val cap = max(canvasW, canvasH).toFloat()
        val shrink = min(1f, cap / max(source.displayWidth, source.displayHeight).coerceAtLeast(1))
        val procW = (source.displayWidth * shrink).toInt().coerceAtLeast(2)
        val procH = (source.displayHeight * shrink).toInt().coerceAtLeast(2)
        val proc = procTargets.getOrPut("proc:${layer.clipId}:${procW}x$procH") { Target(procW, procH) }

        clearTarget(proc)
        if (source.oes) {
            val initVerts = if (source.rotationDeg == 0f) {
                GlUtil.FULL_QUAD
            } else {
                val swapsAxes = (kotlin.math.round(source.rotationDeg).toInt() % 180) != 0
                computeQuadVertices(
                    halfW = (if (swapsAxes) procH else procW) / 2f,
                    halfH = (if (swapsAxes) procW else procH) / 2f,
                    centerX = procW / 2f,
                    centerY = procH / 2f,
                    rotationDeg = source.rotationDeg,
                    canvasW = procW,
                    canvasH = procH,
                    flipV = true
                )
            }
            drawOes(source.texture, proc, initVerts, sourceFor(layer.clipId)?.texMatrix, 1f)
        } else {
            drawTexture2D(source.texture, proc, GlUtil.FULL_QUAD, 1f, premultiply = false)
        }

        var current = proc.texture
        var currentTarget = proc
        val needsPixelMatte = layer.masks.any {
            it.enabled && (it.type == MaskType.LUMA || it.type == MaskType.CHROMA || it.type == MaskType.MAGIC_AI)
        }
        val baseTarget = if (needsPixelMatte || layer.masks.any { it.scope == MaskScope.ISOLATE_EFFECTS }) {
            // Snapshot the ungraded frame: the isolate pass reveals it inside the matte, and
            // pixel-derived masks must be built from the source, not from graded pixels.
            val snapshot = procTargets.getOrPut("base:${layer.clipId}:${procW}x$procH") { Target(procW, procH) }
            clearTarget(snapshot)
            blit(proc.texture, snapshot)
            snapshot
        } else null
        val baseTexture = baseTarget?.texture
        val basePixels = if (needsPixelMatte && baseTarget != null) readPixels(baseTarget) else null
        val aiBitmap = if (basePixels != null &&
            layer.masks.any { it.type == MaskType.MAGIC_AI }
        ) {
            Bitmap.createBitmap(basePixels, procW, procH, Bitmap.Config.ARGB_8888)
        } else null

        var premultiplied = false
        for (pass in layer.fx) {
            val target = otherTarget(currentTarget, proc)
            runFxPass(current, target, procW, procH, pass, layer.chromaKeyHex)
            if (pass.type == EffectType.CHROMA_KEY) premultiplied = true
            current = target.texture
            currentTarget = target
        }
        if (!layer.grade.isNeutral) {
            val target = otherTarget(currentTarget, proc)
            runGradePass(current, target, procW, procH, layer.grade)
            current = target.texture
            currentTarget = target
        }

        if (baseTexture != null && current != baseTexture) {
            val matte = ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                w = procW, h = procH, masks = layer.masks, localMs = layer.localMs,
                desiredScope = MaskScope.ISOLATE_EFFECTS,
                srcPixels = basePixels, srcForAi = aiBitmap,
                aiSubjectMatteProvider = { bmp ->
                    OnnxSpeechAndMaskEngine.computeVideoMagicSubjectMatte(
                        context = context,
                        clipId = layer.clipId,
                        localTimeMs = layer.localMs,
                        bmp = bmp
                    )
                }
            )
            if (matte != null) {
                withMatteTexture(matte, procW, procH) { matteTex ->
                    val target = otherTarget(currentTarget, proc)
                    runIsolatePass(baseTexture, current, matteTex, target, procW, procH)
                    current = target.texture
                    currentTarget = target
                }
            }
        }

        if (layer.masks.any { it.scope == MaskScope.ALPHA_CUTOUT } || layer.roto?.enabled == true) {
            val baseMatte = if (layer.masks.any { it.scope == MaskScope.ALPHA_CUTOUT }) {
                ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                    w = procW, h = procH, masks = layer.masks, localMs = layer.localMs,
                    desiredScope = MaskScope.ALPHA_CUTOUT,
                    srcPixels = basePixels, srcForAi = aiBitmap,
                    aiSubjectMatteProvider = { bmp ->
                        OnnxSpeechAndMaskEngine.computeVideoMagicSubjectMatte(
                            context = context,
                            clipId = layer.clipId,
                            localTimeMs = layer.localMs,
                            bmp = bmp
                        )
                    }
                )
            } else null
            val matte = layer.roto?.takeIf { it.enabled }?.let { roto ->
                com.example.engine.CompositingMathEngine.applyRotoRefinement(baseMatte, procW, procH, roto)
            } ?: baseMatte
            if (matte != null) {
                withMatteTexture(matte, procW, procH) { matteTex ->
                    val target = otherTarget(currentTarget, proc)
                    runCutoutPass(current, matteTex, target, procW, procH)
                    premultiplied = true
                    current = target.texture
                    currentTarget = target
                }
            }
        }

        aiBitmap?.recycle()
        return Processed(current, procW, procH, 0f, fromOes = source.oes, premultiplied = premultiplied)
    }

    /**
     * The target's pixels as ARGB ints, top row first. Used only for masks that analyse the image
     * (luma, chroma, AI subject); every other frame path stays on the GPU.
     */
    private fun readPixels(target: Target): IntArray {
        val w = target.width
        val h = target.height
        val buffer = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buffer)
        buffer.rewind()
        val out = IntArray(w * h)
        val row = ByteArray(w * 4)
        for (y in 0 until h) {
            buffer.get(row)
            val dst = (h - 1 - y) * w
            for (x in 0 until w) {
                val i = x * 4
                val r = row[i].toInt() and 0xFF
                val g = row[i + 1].toInt() and 0xFF
                val b = row[i + 2].toInt() and 0xFF
                val a = row[i + 3].toInt() and 0xFF
                out[dst + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private inline fun withMatteTexture(matte: FloatArray, w: Int, h: Int, block: (Int) -> Unit) {
        val tex = GlUtil.createTexture2D(w, h)
        try {
            GlUtil.uploadMatte(tex, matte, w, h)
            block(tex)
        } finally {
            GlUtil.deleteTexture(tex)
        }
    }

    private fun otherTarget(current: Target, base: Target): Target {
        // Ping-pong between the layer's own target and one shared spare.
        val spare = procTargets.getOrPut("spare:${base.width}x${base.height}") { Target(base.width, base.height) }
        return if (current === base) spare else base
    }

    /** A drawable layer texture: [rawWidth]/[rawHeight] are already in display orientation. */
    private data class Processed(
        val texture: Int,
        val rawWidth: Int,
        val rawHeight: Int,
        val rotationDeg: Float,
        val oes: Boolean = false,
        /** True when the pixels ultimately came from a decoder OES texture (needs V flip). */
        val fromOes: Boolean = false,
        /** True when RGB has already been premultiplied by alpha (chroma key / cutout matte). */
        val premultiplied: Boolean = false
    ) {
        val displayWidth: Int get() = rawWidth
        val displayHeight: Int get() = rawHeight
    }

    // ------------------------------------------------------------------ sources

    private fun videoSource(layer: LayerDraw): SourceEntry {
        val existing = sources[layer.clipId]
        if (existing != null) {
            existing.lastFrame = frameIndex
            return existing
        }
        // Hard cap active hardware decoders to avoid MediaCodec exhaustion on 40-track 4K timelines.
        while (sources.size >= MAX_ACTIVE_VIDEO_SOURCES) {
            val oldest = sources.entries.minByOrNull { it.value.lastFrame } ?: break
            runCatching { oldest.value.source.release() }
            sources.remove(oldest.key)
        }
        val created = SourceEntry(
            VideoSource(context, layer.media.uri, layer.media.trimStartMs.coerceAtLeast(0L) * 1000L),
            frameIndex
        )
        sources[layer.clipId] = created
        return created
    }

    private fun sourceFor(clipId: String): VideoSource? = sources[clipId]?.source

    private fun imageBitmap(layer: LayerDraw): Bitmap? {
        if (GifCodec.isGifSource(layer.media.uri)) {
            val decoded = animatedGifs.getOrPut(layer.clipId) {
                val uri = Uri.parse(layer.media.uri)
                val bytes = runCatching {
                    if (uri.scheme == "content") {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } else {
                        val file = if (uri.scheme == "file") File(uri.path!!) else File(layer.media.uri)
                        if (file.exists()) file.readBytes() else null
                    }
                }.getOrNull()
                (bytes?.let { GifCodec.decode(it) } ?: return null)
            }
            if (decoded.frames.size > 1) {
                val idx = GifCodec.frameIndexAt(decoded.frames, decoded.totalDurationMs, layer.sourceTimeMs, loop = true)
                val prevIdx = gifLastFrameIndex[layer.clipId]
                val cached = images[layer.clipId]
                if (cached != null && !cached.isRecycled && prevIdx == idx) return cached
                val frame = decoded.frames[idx]
                val bmp = Bitmap.createBitmap(frame.argbPixels, frame.width, frame.height, Bitmap.Config.ARGB_8888)
                cached?.takeIf { !it.isRecycled }?.let { runCatching { it.recycle() } }
                images[layer.clipId] = bmp
                gifLastFrameIndex[layer.clipId] = idx
                return bmp
            }
        }
        images[layer.clipId]?.let { if (!it.isRecycled) return it }
        val bmp = decodeBitmap(layer.media.uri) ?: return null
        images[layer.clipId] = bmp
        return bmp
    }

    private fun decodeBitmap(path: String): Bitmap? {
        return runCatching<Bitmap?> {
            val uri = Uri.parse(path)
            if (uri.scheme == "content") {
                val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    ?: return@runCatching null
                val ori = context.contentResolver.openInputStream(uri)?.use { ins ->
                    runCatching {
                        android.media.ExifInterface(ins).getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL
                        )
                    }.getOrDefault(android.media.ExifInterface.ORIENTATION_NORMAL)
                } ?: android.media.ExifInterface.ORIENTATION_NORMAL
                com.example.engine.MediaPipeline.applyExifOrientation(raw, ori)
            } else {
                val file = if (uri.scheme == "file") File(uri.path!!) else File(path)
                val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
                val ori = com.example.engine.MediaPipeline.readExifOrientation(file.absolutePath)
                com.example.engine.MediaPipeline.applyExifOrientation(raw, ori)
            }
        }.getOrNull()
    }

    private fun overlayBitmap(layer: LayerDraw): Bitmap? {
        val clip = layer.overlay?.clip ?: return null
        val cached = overlayCache[clip.id]
        if (cached != null && !cached.second.isRecycled &&
            kotlin.math.abs(cached.first - layer.localMs) < 33L
        ) {
            return cached.second
        }
        val bitmap = when (clip.type) {
            MediaType.TEXT, MediaType.CAPTION -> SrtParserAndFontEngine.renderYouTubeCaptionBitmap(
                clip = clip, localMs = layer.localMs, w = canvasW, h = canvasH
            )
            MediaType.SHAPE -> clip.shapeSpec?.let {
                ShapeAndMaskEngine.renderShapeBitmap(it, layer.localMs, canvasW, canvasH)
            }
            MediaType.OBJECT_3D -> clip.object3D?.let { spec ->
                val tf = com.example.engine.TransformMath.evaluateAt(clip, clip.startTimeMs + layer.localMs)
                com.example.engine.scene3d.Scene3DRenderer.renderObject3DBitmap(
                    spec = spec,
                    transform = tf,
                    width = (canvasW / 2).coerceIn(256, 720),
                    height = (canvasH / 2).coerceIn(256, 720)
                )
            }
            else -> null
        } ?: return null
        cached?.second?.takeIf { it !== bitmap }?.let { runCatching { it.recycle() } }
        overlayCache[clip.id] = layer.localMs to bitmap
        return bitmap
    }

    private fun imageTexture(key: String, bitmap: Bitmap): Int {
        val texture = imageTextures.getOrPut(key) {
            GlUtil.createTexture2D(bitmap.width, bitmap.height)
        }
        GlUtil.uploadBitmap(texture, bitmap)
        return texture
    }

    private fun cleanupSources() {
        if (frameIndex % 60L != 0L) return
        val stale = sources.filterValues { frameIndex - it.lastFrame > 90 }
        for ((id, entry) in stale) {
            entry.source.release()
            sources.remove(id)
        }
    }

    // ------------------------------------------------------------------ passes

    private fun runGradePass(inputTex: Int, target: Target, w: Int, h: Int, grade: ColorGrade) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(gradeProgram)
        bind(inputTex, 0, "uTex")
        uniform3("uLift", grade.lift.r, grade.lift.g, grade.lift.b)
        uniform3("uGamma", grade.gamma.r, grade.gamma.g, grade.gamma.b)
        uniform3("uGain", grade.gain.r, grade.gain.g, grade.gain.b)
        uniform3("uOffset", grade.offset.r, grade.offset.g, grade.offset.b)
        uniform1("uContrast", grade.contrast)
        uniform1("uPivot", grade.pivot)
        uniform1("uSat", (grade.saturation / 50f).coerceIn(0f, 2.5f))
        uniform1("uTemp", grade.temp / 100f)
        uniform1("uTint", grade.tint / 100f)
        uniform1("uExposure", grade.exposure / 100f)
        uniform1("uShadows", grade.shadows / 100f)
        uniform1("uHighlights", grade.highlights / 100f)
        uniform1("uColorBoost", grade.colorBoost / 100f)
        uniform1("uHslEnabled", if (grade.isHslNeutral) 0f else 1f)
        val hslLoc = GLES20.glGetUniformLocation(activeProgram, "uHsl")
        if (hslLoc >= 0) {
            val packed = com.example.engine.ColorMath.packHslUniformArray(grade)
            GLES20.glUniform3fv(hslLoc, 8, packed, 0)
        }
        GlUtil.drawQuad(gradeProgram, GlUtil.FULL_QUAD)
    }

    private fun runFxPass(
        inputTex: Int,
        target: Target,
        w: Int,
        h: Int,
        pass: FxPass,
        chromaHex: Long
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(fxProgram)
        bind(inputTex, 0, "uTex")
        val code = ShaderLib.fxCode(pass.type)
        val isShadow = pass.type == EffectType.DROP_SHADOW
        val keyLong = if (isShadow) pass.colorHex else chromaHex
        val key = keyLong.toInt()
        val effP1 = if (isShadow) pass.p1 * (((keyLong ushr 24) and 0xFF) / 255f) else pass.p1
        uniform1i("uFxType", code)
        uniform3("uParams", effP1, pass.p2, pass.p3)
        uniform3(
            "uKeyColor",
            ((key ushr 16) and 0xFF) / 255f,
            ((key ushr 8) and 0xFF) / 255f,
            (key and 0xFF) / 255f
        )
        GLES20.glUniform2f(GLES20.glGetUniformLocation(fxProgram, "uTexel"), 1f / w, 1f / h)
        uniform1("uTimeSec", (pass.localMs % 60_000L) / 1000f)
        uniform1("uAngleRad", Math.toRadians(pass.angleDeg.toDouble()).toFloat())
        GlUtil.drawQuad(fxProgram, GlUtil.FULL_QUAD)
    }

    private fun runIsolatePass(origTex: Int, fxTex: Int, matteTex: Int, target: Target, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(isolateProgram)
        bind(origTex, 0, "uOrigTex")
        bind(fxTex, 1, "uFxTex")
        bind(matteTex, 2, "uMatteTex")
        GlUtil.drawQuad(isolateProgram, GlUtil.FULL_QUAD)
    }

    private fun runCutoutPass(srcTex: Int, matteTex: Int, target: Target, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(cutoutProgram)
        bind(srcTex, 0, "uTex")
        bind(matteTex, 1, "uMatteTex")
        GlUtil.drawQuad(cutoutProgram, GlUtil.FULL_QUAD)
    }

    private fun runMatteCompositePass(srcTex: Int, matteTex: Int, matteMode: Int, target: Target, w: Int, h: Int) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, w, h)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(matteProgram)
        bind(srcTex, 0, "uTex")
        bind(matteTex, 1, "uMatteTex")
        uniform1i("uMatteMode", matteMode)
        GlUtil.drawQuad(matteProgram, GlUtil.FULL_QUAD)
    }

    private fun blendWithMode(topTex: Int, target: Target, blendModeCode: Int, opacity: Float) {
        clearTarget(canvasB)
        blit(target.texture, canvasB)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(blendProgram)
        bind(canvasB.texture, 0, "uBaseTex")
        bind(topTex, 1, "uTopTex")
        uniform1i("uBlendMode", blendModeCode)
        uniform1("uOpacity", opacity.coerceIn(0f, 1f))
        GlUtil.drawQuad(blendProgram, GlUtil.FULL_QUAD)
    }

    private fun applyAdjustmentLayer(layer: LayerDraw) {
        if (layer.fx.isEmpty() && layer.grade.isNeutral) return
        var curSrc = accum
        var dst = canvasA
        for (pass in layer.fx) {
            clearTarget(dst)
            runFxPass(curSrc.texture, dst, canvasW, canvasH, pass, layer.chromaKeyHex)
            val tmp = curSrc
            curSrc = dst
            dst = if (tmp === accum) canvasB else tmp
        }
        if (!layer.grade.isNeutral) {
            clearTarget(dst)
            runGradePass(curSrc.texture, dst, canvasW, canvasH, layer.grade)
            curSrc = dst
        }
        if (curSrc !== accum) {
            clearTarget(accum)
            blit(curSrc.texture, accum)
        }
    }

    private fun applyCornerPinToVertices(
        rawVertices: FloatArray,
        pin: com.example.model.CornerPinSpec?,
        flipV: Boolean
    ): FloatArray {
        if (pin == null || pin.isIdentity) return rawVertices
        // Corners in quad order: TL/BL/TR/BR mapped from original NDC box
        val minX = min(min(rawVertices[0], rawVertices[4]), min(rawVertices[8], rawVertices[12]))
        val maxX = max(max(rawVertices[0], rawVertices[4]), max(rawVertices[8], rawVertices[12]))
        val minY = min(min(rawVertices[1], rawVertices[5]), min(rawVertices[9], rawVertices[13]))
        val maxY = max(max(rawVertices[1], rawVertices[5]), max(rawVertices[9], rawVertices[13]))
        val spanX = (maxX - minX).coerceAtLeast(0.01f)
        val spanY = (maxY - minY).coerceAtLeast(0.01f)
        val out = rawVertices.copyOf()
        val uvs = arrayOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f)
        for (idx in 0 until 4) {
            val (u, v) = uvs[idx]
            val (wu, wv) = com.example.engine.CompositingMathEngine.mapCornerPin(pin, u, v)
            val ndcX = minX + wu * spanX
            val ndcY = maxY - wv * spanY
            out[idx * 4] = ndcX
            out[idx * 4 + 1] = ndcY
        }
        return out
    }

    private fun runTransition(layer: LayerDraw, type: GLTransitionType, progress: Float) {
        val program = transitionProgram(type)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, transTarget.fbo)
        GLES20.glViewport(0, 0, canvasW, canvasH)
        GLES20.glDisable(GLES20.GL_BLEND)
        useProgram(program)
        bind(fromTarget.texture, 0, "uFromTex")
        bind(toTarget.texture, 1, "uToTex")
        val progLoc = GLES20.glGetUniformLocation(program, "progress")
        if (progLoc >= 0) GLES20.glUniform1f(progLoc, progress.coerceIn(0.001f, 0.999f))
        val smooth = layer.transition?.smoothness ?: 0.28f
        val smoothLoc = GLES20.glGetUniformLocation(program, "smoothness")
        if (smoothLoc >= 0) GLES20.glUniform1f(smoothLoc, smooth.coerceIn(0.02f, 1f))
        val angle = layer.transition?.angleDeg ?: 0f
        val rad = Math.toRadians(angle.toDouble())
        val dirLoc = GLES20.glGetUniformLocation(program, "direction")
        if (dirLoc >= 0) GLES20.glUniform2f(dirLoc, cos(rad).toFloat(), sin(rad).toFloat())
        val ratioLoc = GLES20.glGetUniformLocation(program, "ratio")
        if (ratioLoc >= 0) GLES20.glUniform1f(ratioLoc, canvasW.toFloat() / canvasH.coerceAtLeast(1).toFloat())
        val colorLoc = GLES20.glGetUniformLocation(program, "color")
        if (colorLoc >= 0) GLES20.glUniform3f(colorLoc, 0.9f, 0.4f, 0.2f)
        GlUtil.drawQuad(program, GlUtil.FULL_QUAD)
    }

    private fun transitionProgram(type: GLTransitionType): Int =
        transitionPrograms.getOrPut(type) {
            GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.transitionFragment(type))
        }

    // ------------------------------------------------------------------ primitives

    private fun clearTarget(target: Target) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    private fun clearSolidBlack(target: Target) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
    }

    private fun applyCornerUniforms(
        cornerRadius: Float,
        cropRect: FloatArray?,
        quadW: Float,
        quadH: Float
    ) {
        val rLoc = GLES20.glGetUniformLocation(activeProgram, "uCornerRadius")
        if (rLoc >= 0) GLES20.glUniform1f(rLoc, cornerRadius.coerceIn(0f, 0.5f))
        val cLoc = GLES20.glGetUniformLocation(activeProgram, "uCropRect")
        if (cLoc >= 0) {
            val cr = cropRect
            if (cr != null && cr.size >= 4) {
                GLES20.glUniform4f(cLoc, cr[0], cr[1], cr[2], cr[3])
            } else {
                GLES20.glUniform4f(cLoc, 0f, 0f, 1f, 1f)
            }
        }
        val qLoc = GLES20.glGetUniformLocation(activeProgram, "uQuadSize")
        if (qLoc >= 0) GLES20.glUniform2f(qLoc, quadW.coerceAtLeast(1f), quadH.coerceAtLeast(1f))
    }

    private fun drawTexture2D(
        texture: Int,
        target: Target,
        vertices: FloatArray,
        alpha: Float,
        premultiply: Boolean,
        cornerRadius: Float = 0f,
        cropRect: FloatArray? = null,
        quadW: Float = target.width.toFloat(),
        quadH: Float = target.height.toFloat()
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        val prog = if (premultiply) drawProgram else premultDrawProgram
        useProgram(prog)
        enablePremultipliedBlend(true)
        bind(texture, 0, "uTex")
        uniform1("uAlpha", alpha)
        applyCornerUniforms(cornerRadius, cropRect, quadW, quadH)
        GlUtil.drawQuad(prog, vertices)
    }

    private fun drawOes(
        texture: Int,
        target: Target,
        vertices: FloatArray,
        texMatrix: FloatArray?,
        alpha: Float,
        cornerRadius: Float = 0f,
        cropRect: FloatArray? = null,
        quadW: Float = target.width.toFloat(),
        quadH: Float = target.height.toFloat()
    ) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(oesProgram)
        enablePremultipliedBlend(true)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(oesProgram, "uTex"), 0)
        if (texMatrix != null) {
            GLES20.glUniformMatrix4fv(
                GLES20.glGetUniformLocation(oesProgram, "uTexMatrix"), 1, false, texMatrix, 0
            )
        }
        uniform1("uAlpha", alpha)
        applyCornerUniforms(cornerRadius, cropRect, quadW, quadH)
        GlUtil.drawQuad(oesProgram, vertices)
    }

    private fun blit(texture: Int, target: Target) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(blitProgram)
        GLES20.glDisable(GLES20.GL_BLEND)
        bind(texture, 0, "uTex")
        GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)
    }

    /** Premultiplied source-over from an already-premultiplied FBO texture. */
    private fun blend(texture: Int, target: Target, alpha: Float) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, target.fbo)
        GLES20.glViewport(0, 0, target.width, target.height)
        useProgram(premultDrawProgram)
        enablePremultipliedBlend(true)
        bind(texture, 0, "uTex")
        uniform1("uAlpha", alpha)
        applyCornerUniforms(0f, null, target.width.toFloat(), target.height.toFloat())
        GlUtil.drawQuad(premultDrawProgram, GlUtil.FULL_QUAD)
    }

    private fun enablePremultipliedBlend(enabled: Boolean) {
        if (!enabled) {
            GLES20.glDisable(GLES20.GL_BLEND)
            return
        }
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    private fun present() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, outW, outH)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        val scale = min(outW.toFloat() / canvasW, outH.toFloat() / canvasH)
        val vw = (canvasW * scale).toInt().coerceAtLeast(1)
        val vh = (canvasH * scale).toInt().coerceAtLeast(1)
        GLES20.glViewport((outW - vw) / 2, (outH - vh) / 2, vw, vh)
        useProgram(blitProgram)
        bind(accum.texture, 0, "uTex")
        GlUtil.drawQuad(blitProgram, GlUtil.FULL_QUAD)
    }

    private var activeProgram = 0

    private fun useProgram(program: Int) {
        GLES20.glUseProgram(program)
        activeProgram = program
    }

    private fun bind(texture: Int, unit: Int, uniform: String) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(activeProgram, uniform), unit)
    }

    private fun uniform1(name: String, value: Float) {
        GLES20.glUniform1f(GLES20.glGetUniformLocation(activeProgram, name), value)
    }

    private fun uniform1i(name: String, value: Int) {
        GLES20.glUniform1i(GLES20.glGetUniformLocation(activeProgram, name), value)
    }

    private fun uniform3(name: String, a: Float, b: Float, c: Float) {
        GLES20.glUniform3f(GLES20.glGetUniformLocation(activeProgram, name), a, b, c)
    }

    private fun quadVertices(
        halfW: Float,
        halfH: Float,
        centerX: Float,
        centerY: Float,
        rotationDeg: Float,
        flipV: Boolean = false,
        uMin: Float = 0f,
        vMin: Float = 0f,
        uMax: Float = 1f,
        vMax: Float = 1f
    ): FloatArray = computeQuadVertices(
        halfW = halfW,
        halfH = halfH,
        centerX = centerX,
        centerY = centerY,
        rotationDeg = rotationDeg,
        canvasW = canvasW,
        canvasH = canvasH,
        flipV = flipV,
        uMin = uMin,
        vMin = vMin,
        uMax = uMax,
        vMax = vMax
    )

    companion object {
        const val MAX_ACTIVE_VIDEO_SOURCES = 8
        const val MAX_PROC_TARGETS = 8
        const val MAX_IMAGE_TEXTURES = 16
        const val MAX_OVERLAY_CACHE = 24
        const val MAX_CACHED_IMAGES = 16

        /**
         * Builds a 4-vertex triangle-strip quad `(ndcX, ndcY, u, v)`.
         * Screen corner Y always derives from unflipped [cy] so [flipV] only inverts texture V
         * (keeping bitmaps upright with `flipV = false` and OES/FBO video upright with `flipV = true`).
         */
        internal fun computeQuadVertices(
            halfW: Float,
            halfH: Float,
            centerX: Float,
            centerY: Float,
            rotationDeg: Float,
            canvasW: Int,
            canvasH: Int,
            flipV: Boolean = false,
            uMin: Float = 0f,
            vMin: Float = 0f,
            uMax: Float = 1f,
            vMax: Float = 1f
        ): FloatArray {
            val rad = Math.toRadians(rotationDeg.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            val out = FloatArray(16)
            val corners = arrayOf(
                floatArrayOf(0f, 0f), floatArrayOf(1f, 0f),
                floatArrayOf(0f, 1f), floatArrayOf(1f, 1f)
            )
            for (index in 0 until 4) {
                val nx = corners[index][0]
                val cy = corners[index][1]
                val u = uMin + nx * (uMax - uMin)
                val rawV = vMin + cy * (vMax - vMin)
                val v = if (flipV) 1f - rawV else rawV
                val x = (nx - 0.5f) * halfW * 2f
                val y = (cy - 0.5f) * halfH * 2f
                val rx = x * c - y * s
                val ry = x * s + y * c
                val sx = centerX + rx
                val sy = centerY + ry
                out[index * 4] = 2f * sx / canvasW - 1f
                out[index * 4 + 1] = 1f - 2f * sy / canvasH
                out[index * 4 + 2] = u
                out[index * 4 + 3] = v
            }
            return out
        }

        /**
         * Determines whether [SurfaceTexture.getTransformMatrix] ([texMatrix]) has already applied
         * the container's [sourceRotationDeg] metadata. Android hardware/platform MediaCodec decoders
         * push BufferQueue rotation into `texMatrix`; adding [sourceRotationDeg] again in the
         * compositor quad would double-rotate and distort the exported clip.
         */
        internal fun resolveResidualVideoRotation(sourceRotationDeg: Int, texMatrix: FloatArray?): Float {
            val norm = ((sourceRotationDeg % 360) + 360) % 360
            if (norm == 0) return 0f
            if (texMatrix == null || texMatrix.size < 16) return norm.toFloat()
            val m0 = texMatrix[0]
            val m1 = texMatrix[1]
            val m4 = texMatrix[4]
            val m5 = texMatrix[5]
            return when (norm) {
                90, 270 -> {
                    val matrixRotated90 = kotlin.math.abs(m1) > 0.5f && kotlin.math.abs(m4) > 0.5f
                    if (matrixRotated90) 0f else norm.toFloat()
                }
                180 -> {
                    val matrixRotated180 = m0 < -0.5f && m5 > 0.5f && kotlin.math.abs(m1) < 0.25f
                    if (matrixRotated180) 0f else 180f
                }
                else -> {
                    val unrotatedFlip = m0 > 0.5f && m5 < -0.5f && kotlin.math.abs(m1) < 0.25f
                    if (unrotatedFlip) norm.toFloat() else 0f
                }
            }
        }
    }

    fun release() {
        for (entry in sources.values) runCatching { entry.source.release() }
        sources.clear()
        for (target in procTargets.values) runCatching { target.release() }
        procTargets.clear()
        for (target in listOf(accum, canvasA, canvasB, transTarget, fromTarget, toTarget)) {
            runCatching { target.release() }
        }
        for (bitmap in images.values) runCatching { bitmap.recycle() }
        images.clear()
        animatedGifs.clear()
        gifLastFrameIndex.clear()
        for (id in imageTextures.values) runCatching { GlUtil.deleteTexture(id) }
        imageTextures.clear()
        for ((_, bitmap) in overlayCache.values) runCatching { bitmap.recycle() }
        overlayCache.clear()
        listOf(drawProgram, premultDrawProgram, oesProgram, blitProgram, gradeProgram, fxProgram, cutoutProgram, isolateProgram, blendProgram, matteProgram)
            .forEach { runCatching { GLES20.glDeleteProgram(it) } }
        transitionPrograms.values.forEach { runCatching { GLES20.glDeleteProgram(it) } }
        transitionPrograms.clear()
    }
}
