package com.example.render.preview

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.view.Surface
import android.view.TextureView
import com.example.engine.ShapeAndMaskEngine
import com.example.model.ClipMask
import com.example.model.ColorGrade
import com.example.model.EffectType
import com.example.model.MaskScope
import com.example.render.FxPass
import com.example.render.gl.EglCore
import com.example.render.gl.GlUtil
import com.example.render.gl.ShaderLib
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * A lane surface that shows a player's output with the clip's grade, visual FX and masks applied,
 * using the same GLSL the export compositor uses.
 *
 * Performance characteristics:
 * - Dedicated render thread at [Process.THREAD_PRIORITY_DISPLAY] (matching Graden's GradeGl).
 * - Coalesced frame draws via [drawPending] so bursts never queue redundant swaps.
 * - Dirty-checked [setLook] so unchanged 60/120 Hz playhead ticks never trigger extra swaps.
 * - Direct single-pass OES -> window draw when grade/FX/masks are neutral (zero FBO copy).
 * - Pre-queried uniform/attrib locations and reusable direct quad/matte buffers (no per-frame GC).
 * - Downscaled matte rasterization (<= 320 px long edge, GPU bilinearly filtered) refreshed at 10 Hz.
 * - [setDrawEnabled] pauses GPU swaps while the paused composite bitmap owns the viewport,
 *   keeping the EGL context and decoder surface warm for instant zero-flash playback start.
 */
class GradedVideoView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {

    /** Give this to the player: `player.setVideoSurface(view.videoSurface)`. */
    @Volatile
    var videoSurface: Surface? = null
        private set

    /** Called on the render thread once [videoSurface] is usable. */
    @Volatile
    var onSurfaceReady: ((Surface) -> Unit)? = null

    /** Called on the render thread just before [videoSurface] is released. */
    @Volatile
    var onSurfaceRelease: (() -> Unit)? = null

    /** Called once on the main thread after a live video frame is swapped onto the surface. */
    @Volatile
    var onFirstFramePresented: (() -> Unit)? = null

    private val lookLock = Any()
    private var grade: ColorGrade = ColorGrade()
    private var fx: List<FxPass> = emptyList()
    private var masks: List<ClipMask> = emptyList()
    private var localMs: Long = 0L
    private var chromaHex: Long = 0L
    private var cropLeft: Float = 0f
    private var cropTop: Float = 0f
    private var cropRight: Float = 0f
    private var cropBottom: Float = 0f
    private var cropCornerRadius: Float = 0f
    private var lookDirty = true
    @Volatile private var sourceVideoW: Int = 0
    @Volatile private var sourceVideoH: Int = 0
    private val notifyFirstFrame = AtomicBoolean(false)

    private class Matte(val texture: Int, val bucket: Long, val key: Int, val w: Int, val h: Int)

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var renderer: LaneRenderer? = null
    private var windowInputSurface: Surface? = null

    private val drawPending = AtomicBoolean(false)
    private val frameAvailable = AtomicBoolean(false)
    private val forceRedraw = AtomicBoolean(false)
    @Volatile private var drawEnabled = true
    @Volatile private var destroyed = false

    init {
        // Keep TextureView non-opaque for its entire lifetime so rounded-corner crops, masks,
        // chroma keys, and alpha=0 parked slots never trigger HWUI layer teardown/rebuild flashes.
        isOpaque = false
        surfaceTextureListener = this
    }

    /**
     * Tells the renderer the actual decoded video dimensions so offscreen grade/FX FBOs never
     * shade more pixels than the decoder produces (e.g., 1:4 proxy grades at proxy resolution).
     */
    fun setSourceVideoSize(videoW: Int, videoH: Int) {
        if (videoW <= 0 || videoH <= 0) return
        if (videoW == sourceVideoW && videoH == sourceVideoH) return
        sourceVideoW = videoW
        sourceVideoH = videoH
        handler?.post { renderer?.updateSourceSize(videoW, videoH) }
    }

    /**
     * Enables or pauses GPU presentation for this lane. While false (e.g. parked slot or paused
     * with the exact composite visible on top), incoming decoder frames are still drained into
     * the OES texture so the decoder BufferQueue never stalls, while shader passes and swaps wait.
     */
    fun setDrawEnabled(enabled: Boolean) {
        if (drawEnabled == enabled) return
        drawEnabled = enabled
        if (enabled) {
            notifyFirstFrame.set(true)
            forceRedraw.set(true)
            scheduleDraw()
        } else {
            notifyFirstFrame.set(false)
        }
    }

    /** Publishes what to draw. Skips scheduling a redraw when nothing visually changed. */
    fun setLook(
        grade: ColorGrade,
        fx: List<FxPass>,
        masks: List<ClipMask>,
        localMs: Long,
        chromaHex: Long,
        cropLeft: Float = 0f,
        cropTop: Float = 0f,
        cropRight: Float = 0f,
        cropBottom: Float = 0f,
        cropCornerRadius: Float = 0f
    ) {
        val safeRadius = cropCornerRadius.coerceIn(0f, 0.5f)
        val (shouldDraw, masksChanged) = synchronized(lookLock) {
            val masksDiff = this.masks != masks
            val gradeDiff = this.grade != grade
            val fxDiff = this.fx != fx
            val chromaDiff = this.chromaHex != chromaHex
            val cropDiff = kotlin.math.abs(this.cropLeft - cropLeft) > 0.0005f ||
                kotlin.math.abs(this.cropTop - cropTop) > 0.0005f ||
                kotlin.math.abs(this.cropRight - cropRight) > 0.0005f ||
                kotlin.math.abs(this.cropBottom - cropBottom) > 0.0005f ||
                kotlin.math.abs(this.cropCornerRadius - safeRadius) > 0.0005f
            val timeSensitive = (masks.isNotEmpty() && (localMs / 100L) != (this.localMs / 100L)) ||
                (fx.any { isTimeAnimatedFx(it.type) } && (localMs / 40L) != (this.localMs / 40L))

            val changed = masksDiff || gradeDiff || fxDiff || chromaDiff || cropDiff || timeSensitive
            if (changed) {
                this.grade = grade
                this.fx = fx
                this.masks = masks
                this.localMs = localMs
                this.chromaHex = chromaHex
                this.cropLeft = cropLeft
                this.cropTop = cropTop
                this.cropRight = cropRight
                this.cropBottom = cropBottom
                this.cropCornerRadius = safeRadius
                this.lookDirty = true
            }
            (changed && drawEnabled) to masksDiff
        }
        if (masksChanged) handler?.post { renderer?.invalidateMasks() }
        if (shouldDraw) scheduleDraw()
    }

    private fun isTimeAnimatedFx(type: EffectType): Boolean =
        type == EffectType.FILM_GRAIN || type == EffectType.GLITCH_VHS ||
            type == EffectType.ECHO_TRAIL || type == EffectType.DISPLACEMENT ||
            type == EffectType.CAMERA_SHAKE || type == EffectType.HALATION

    private fun scheduleDraw() {
        val h = handler ?: return
        if (destroyed) return
        if (drawPending.compareAndSet(false, true)) {
            h.post {
                drawPending.set(false)
                renderer?.draw()
            }
        }
    }

    // ------------------------------------------------------------------ TextureView callbacks

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        destroyed = false
        drawPending.set(false)
        val safeW = width.coerceAtLeast(2)
        val safeH = height.coerceAtLeast(2)
        surface.setDefaultBufferSize(safeW, safeH)
        val inputSurface = Surface(surface)
        windowInputSurface = inputSurface
        val t = HandlerThread("lane-grade", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        thread = t
        val h = Handler(t.looper)
        handler = h
        h.post {
            var egl: EglCore? = null
            var window: android.opengl.EGLSurface? = null
            runCatching {
                val core = EglCore()
                egl = core
                val win = core.createWindowSurface(inputSurface)
                window = win
                core.makeCurrent(win)
                val r = LaneRenderer(core, win, safeW, safeH, h)
                renderer = r
                videoSurface = r.playerSurface
                onSurfaceReady?.invoke(r.playerSurface)
                if (drawEnabled) r.draw()
            }.onFailure {
                window?.let { win -> runCatching { egl?.destroySurface(win) } }
                runCatching { egl?.release() }
                runCatching { inputSurface.release() }
                windowInputSurface = null
                t.quitSafely()
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        val safeW = width.coerceAtLeast(2)
        val safeH = height.coerceAtLeast(2)
        surface.setDefaultBufferSize(safeW, safeH)
        handler?.post {
            renderer?.resize(safeW, safeH)
            if (drawEnabled) renderer?.draw()
        }
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        destroyed = true
        drawPending.set(false)
        stopRenderer()
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

    private fun onFrame() {
        frameAvailable.set(true)
        val h = handler
        if (h != null && Looper.myLooper() == h.looper) {
            renderer?.draw()
        } else {
            scheduleDraw()
        }
    }

    private fun stopRenderer() {
        val h = handler
        val t = thread
        val inputSurface = windowInputSurface
        handler = null
        thread = null
        windowInputSurface = null
        if (h == null) {
            runCatching { inputSurface?.release() }
            t?.quitSafely()
            return
        }
        h.post {
            // Detach before release: the player must not render into a dead surface.
            runCatching { onSurfaceRelease?.invoke() }
            runCatching { renderer?.release() }
            renderer = null
            videoSurface = null
            runCatching { inputSurface?.release() }
            t?.quitSafely()
        }
    }

    // ------------------------------------------------------------------ program helpers

    private class OesProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uTexMatrix = GLES20.glGetUniformLocation(id, "uTexMatrix")
        val uAlpha = GLES20.glGetUniformLocation(id, "uAlpha")
        val uCornerRadius = GLES20.glGetUniformLocation(id, "uCornerRadius")
        val uCropRect = GLES20.glGetUniformLocation(id, "uCropRect")
        val uQuadSize = GLES20.glGetUniformLocation(id, "uQuadSize")
    }

    private class RoundOesProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uTexMatrix = GLES20.glGetUniformLocation(id, "uTexMatrix")
        val uCornerRadius = GLES20.glGetUniformLocation(id, "uCornerRadius")
        val uCropRect = GLES20.glGetUniformLocation(id, "uCropRect")
        val uQuadSize = GLES20.glGetUniformLocation(id, "uQuadSize")
    }

    private class BlitProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uCornerRadius = GLES20.glGetUniformLocation(id, "uCornerRadius")
        val uCropRect = GLES20.glGetUniformLocation(id, "uCropRect")
        val uQuadSize = GLES20.glGetUniformLocation(id, "uQuadSize")
    }

    private companion object {
        const val PREVIEW_ROUND_OES_VERTEX = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            varying vec2 vLocal;
            uniform mat4 uTexMatrix;
            uniform vec4 uCropRect;
            void main() {
                vUv = (uTexMatrix * vec4(aUv, 0.0, 1.0)).xy;
                vec2 span = max(uCropRect.zw - uCropRect.xy, vec2(0.001));
                vLocal = ((aPos * 0.5 + 0.5) - uCropRect.xy) / span;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        const val PREVIEW_ROUND_OES_FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vUv;
            varying vec2 vLocal;
            uniform samplerExternalOES uTex;
            uniform float uCornerRadius;
            uniform vec2 uQuadSize;
            float roundedAlpha() {
                if (uCornerRadius <= 0.001) return 1.0;
                vec2 halfSz = max(uQuadSize * 0.5, vec2(1.0));
                vec2 p = abs(vLocal - 0.5) * uQuadSize;
                float r = min(uCornerRadius * min(uQuadSize.x, uQuadSize.y), min(halfSz.x, halfSz.y));
                vec2 q = p - (halfSz - vec2(r));
                float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                return 1.0 - smoothstep(-1.0, 1.0, dist);
            }
            void main() {
                vec4 c = texture2D(uTex, vUv);
                float a = c.a * roundedAlpha();
                gl_FragColor = vec4(c.rgb * a, a);
            }
        """

        const val PREVIEW_ROUND_BLIT_VERTEX = """
            attribute vec2 aPos;
            attribute vec2 aUv;
            varying vec2 vUv;
            varying vec2 vLocal;
            uniform vec4 uCropRect;
            void main() {
                vUv = aUv;
                vec2 span = max(uCropRect.zw - uCropRect.xy, vec2(0.001));
                vLocal = ((aPos * 0.5 + 0.5) - uCropRect.xy) / span;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        const val PREVIEW_LOCAL_ROUND_BLIT_FRAGMENT = """
            precision mediump float;
            varying vec2 vUv;
            varying vec2 vLocal;
            uniform sampler2D uTex;
            uniform float uCornerRadius;
            uniform vec2 uQuadSize;
            float roundedAlpha() {
                if (uCornerRadius <= 0.001) return 1.0;
                vec2 halfSz = max(uQuadSize * 0.5, vec2(1.0));
                vec2 p = abs(vLocal - 0.5) * uQuadSize;
                float r = min(uCornerRadius * min(uQuadSize.x, uQuadSize.y), min(halfSz.x, halfSz.y));
                vec2 q = p - (halfSz - vec2(r));
                float dist = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
                return 1.0 - smoothstep(-1.0, 1.0, dist);
            }
            void main() {
                vec4 c = texture2D(uTex, vUv);
                float a = c.a * roundedAlpha();
                gl_FragColor = vec4(c.rgb * a, a);
            }
        """
    }

    private class GradeProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uLift = GLES20.glGetUniformLocation(id, "uLift")
        val uGamma = GLES20.glGetUniformLocation(id, "uGamma")
        val uGain = GLES20.glGetUniformLocation(id, "uGain")
        val uOffset = GLES20.glGetUniformLocation(id, "uOffset")
        val uContrast = GLES20.glGetUniformLocation(id, "uContrast")
        val uPivot = GLES20.glGetUniformLocation(id, "uPivot")
        val uSat = GLES20.glGetUniformLocation(id, "uSat")
        val uTemp = GLES20.glGetUniformLocation(id, "uTemp")
        val uTint = GLES20.glGetUniformLocation(id, "uTint")
        val uExposure = GLES20.glGetUniformLocation(id, "uExposure")
        val uShadows = GLES20.glGetUniformLocation(id, "uShadows")
        val uHighlights = GLES20.glGetUniformLocation(id, "uHighlights")
        val uColorBoost = GLES20.glGetUniformLocation(id, "uColorBoost")
        val uHslEnabled = GLES20.glGetUniformLocation(id, "uHslEnabled")
        val uHsl = GLES20.glGetUniformLocation(id, "uHsl")
    }

    private class FxProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uFxType = GLES20.glGetUniformLocation(id, "uFxType")
        val uParams = GLES20.glGetUniformLocation(id, "uParams")
        val uKeyColor = GLES20.glGetUniformLocation(id, "uKeyColor")
        val uTexel = GLES20.glGetUniformLocation(id, "uTexel")
        val uTimeSec = GLES20.glGetUniformLocation(id, "uTimeSec")
        val uAngleRad = GLES20.glGetUniformLocation(id, "uAngleRad")
    }

    private class CutoutProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uTex = GLES20.glGetUniformLocation(id, "uTex")
        val uMatteTex = GLES20.glGetUniformLocation(id, "uMatteTex")
    }

    private class IsolateProg(val id: Int) {
        val aPos = GLES20.glGetAttribLocation(id, "aPos")
        val aUv = GLES20.glGetAttribLocation(id, "aUv")
        val uOrigTex = GLES20.glGetUniformLocation(id, "uOrigTex")
        val uFxTex = GLES20.glGetUniformLocation(id, "uFxTex")
        val uMatteTex = GLES20.glGetUniformLocation(id, "uMatteTex")
    }

    // ------------------------------------------------------------------ renderer

    private inner class LaneRenderer(
        private val egl: EglCore,
        private val window: android.opengl.EGLSurface,
        initialWidth: Int,
        initialHeight: Int,
        glHandler: Handler
    ) {
        private val oes = GlUtil.createOesTexture()
        private val source = SurfaceTexture(oes)
        val playerSurface: Surface = Surface(source)

        private val oesProg = OesProg(GlUtil.link(ShaderLib.OES_VERTEX, ShaderLib.OES_DRAW_FRAGMENT))
        private val roundOesProg = RoundOesProg(GlUtil.link(PREVIEW_ROUND_OES_VERTEX, PREVIEW_ROUND_OES_FRAGMENT))
        private val blitProg = BlitProg(GlUtil.link(PREVIEW_ROUND_BLIT_VERTEX, PREVIEW_LOCAL_ROUND_BLIT_FRAGMENT))
        private val gradeProg = GradeProg(GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.COLOR_GRADE_FRAGMENT))
        private val fxProg = FxProg(GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.VISUAL_FX_FRAGMENT))
        private val cutoutProg = CutoutProg(GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ALPHA_CUTOUT_FRAGMENT))
        private val isolateProg = IsolateProg(GlUtil.link(ShaderLib.QUAD_VERTEX, ShaderLib.ISOLATE_MASK_FRAGMENT))

        private val quadBuf: FloatBuffer = ByteBuffer.allocateDirect(GlUtil.FULL_QUAD.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(GlUtil.FULL_QUAD).position(0) }

        private val outQuadBuf: FloatBuffer = ByteBuffer.allocateDirect(GlUtil.FULL_QUAD.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply { put(GlUtil.FULL_QUAD).position(0) }

        private var lastCl = -1f
        private var lastCt = -1f
        private var lastCr = -1f
        private var lastCb = -1f
        private var cachedHslGrade: ColorGrade? = null
        private var cachedHslPacked: FloatArray? = null

        private val texMatrix = FloatArray(16)
        private var hasTextureA = false
        private var hasOesFrame = false
        private var isWindowCurrent = true

        private var width = initialWidth
        private var height = initialHeight
        private var fboWidth = 0
        private var fboHeight = 0

        // Lazily allocated FBOs: neutral video takes the direct single-pass OES -> window path.
        // Sized to decoded video dimensions so proxy grading runs at proxy pixel count (up to 16x faster).
        private var textureA = 0
        private var fboA = 0
        private var textureB = 0
        private var fboB = 0
        private var textureOrig = 0
        private var fboOrig = 0

        private val mattes = HashMap<MaskScope, Matte>()
        private var matteBuf: ByteBuffer? = null

        init {
            source.setOnFrameAvailableListener({ onFrame() }, glHandler)
        }

        fun resize(w: Int, h: Int) {
            if (w == width && h == height) return
            width = w
            height = h
            val (tw, th) = computeFboSize()
            if (tw != fboWidth || th != fboHeight) releaseTargets()
            synchronized(lookLock) { lookDirty = true }
        }

        fun updateSourceSize(vw: Int, vh: Int) {
            if (vw <= 0 || vh <= 0) return
            val (tw, th) = computeFboSize()
            if (fboA != 0 && fboWidth > 0 && fboHeight > 0) {
                val wDiff = kotlin.math.abs(tw - fboWidth).toFloat() / fboWidth.coerceAtLeast(1)
                val hDiff = kotlin.math.abs(th - fboHeight).toFloat() / fboHeight.coerceAtLeast(1)
                if (wDiff > 0.15f || hDiff > 0.15f) {
                    releaseTargets()
                    synchronized(lookLock) { lookDirty = true }
                    if (drawEnabled) scheduleDraw()
                }
            }
        }

        private fun computeFboSize(): Pair<Int, Int> {
            val viewLong = max(width, height).coerceAtLeast(2)
            val srcLong = max(sourceVideoW, sourceVideoH)
            val capLong = if (srcLong > 0) minOf(viewLong, srcLong.coerceAtLeast(2), 960) else minOf(viewLong, 720)
            val scale = minOf(1f, capLong.toFloat() / viewLong.toFloat())
            return (width * scale).toInt().coerceAtLeast(2) to (height * scale).toInt().coerceAtLeast(2)
        }

        fun invalidateMasks() {
            mattes.values.forEach { runCatching { GlUtil.deleteTexture(it.texture) } }
            mattes.clear()
        }

        private fun ensurePingPongTargets() {
            val (tw, th) = computeFboSize()
            if (fboA != 0 && fboB != 0 && fboWidth == tw && fboHeight == th) return
            releaseTargets()
            fboWidth = tw
            fboHeight = th
            textureA = GlUtil.createTexture2D(fboWidth, fboHeight)
            fboA = GlUtil.createFbo(textureA)
            textureB = GlUtil.createTexture2D(fboWidth, fboHeight)
            fboB = GlUtil.createFbo(textureB)
            hasTextureA = false
        }

        private fun ensureOrigTarget() {
            if (textureOrig != 0) return
            val tw = if (fboWidth > 0) fboWidth else width
            val th = if (fboHeight > 0) fboHeight else height
            textureOrig = GlUtil.createTexture2D(tw, th)
            fboOrig = GlUtil.createFbo(textureOrig)
        }

        private fun updateOutQuad(cl: Float, ct: Float, cr: Float, cb: Float) {
            if (cl == lastCl && ct == lastCt && cr == lastCr && cb == lastCb) return
            lastCl = cl; lastCt = ct; lastCr = cr; lastCb = cb
            val uMin = cl.coerceIn(0f, 0.48f)
            val uMax = (1f - cr).coerceIn(uMin + 0.1f, 1f)
            val vMin = cb.coerceIn(0f, 0.48f)
            val vMax = (1f - ct).coerceIn(vMin + 0.1f, 1f)
            // True crop: shrink the rendered quad to its exact uncropped NDC sub-rect so
            // cropping slices off edges without zooming and keeps masks 1:1 aligned.
            val xMin = -1f + 2f * uMin
            val xMax = -1f + 2f * uMax
            val yMin = -1f + 2f * vMin
            val yMax = -1f + 2f * vMax
            outQuadBuf.clear()
            outQuadBuf.put(xMin); outQuadBuf.put(yMin); outQuadBuf.put(uMin); outQuadBuf.put(vMin)
            outQuadBuf.put(xMax); outQuadBuf.put(yMin); outQuadBuf.put(uMax); outQuadBuf.put(vMin)
            outQuadBuf.put(xMin); outQuadBuf.put(yMax); outQuadBuf.put(uMin); outQuadBuf.put(vMax)
            outQuadBuf.put(xMax); outQuadBuf.put(yMax); outQuadBuf.put(uMax); outQuadBuf.put(vMax)
            outQuadBuf.position(0)
        }

        private fun drawQuadBuf(buf: FloatBuffer, aPos: Int, aUv: Int) {
            if (aPos >= 0) {
                buf.position(0)
                GLES20.glEnableVertexAttribArray(aPos)
                GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, buf)
            }
            if (aUv >= 0) {
                buf.position(2)
                GLES20.glEnableVertexAttribArray(aUv)
                GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, buf)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        }

        private fun drawQuadCached(aPos: Int, aUv: Int) {
            drawQuadBuf(quadBuf, aPos, aUv)
        }

        fun draw() {
            if (destroyed) return
            if (!isWindowCurrent) {
                egl.makeCurrent(window)
                isWindowCurrent = true
            }
            // Consume frameAvailable BEFORE updateTexImage so concurrent frames are never lost.
            val freshFrame = frameAvailable.getAndSet(false)
            if (freshFrame) {
                val updated = runCatching {
                    source.updateTexImage()
                    source.getTransformMatrix(texMatrix)
                    true
                }.getOrDefault(false)
                if (updated) {
                    hasOesFrame = true
                    hasTextureA = false
                }
            }
            // While parked or paused behind the composite, still drain decoded frames above so
            // the MediaCodec BufferQueue never stalls, then skip shading and buffer swaps.
            if (!drawEnabled) return

            val gradeSnapshot: ColorGrade
            val fxSnapshot: List<FxPass>
            val masksSnapshot: List<ClipMask>
            val localSnapshot: Long
            val chromaSnapshot: Long
            val cl: Float
            val ct: Float
            val cr: Float
            val cb: Float
            val cRad: Float
            val dirty: Boolean
            synchronized(lookLock) {
                gradeSnapshot = grade
                fxSnapshot = fx
                masksSnapshot = masks
                localSnapshot = localMs
                chromaSnapshot = chromaHex
                cl = cropLeft
                ct = cropTop
                cr = cropRight
                cb = cropBottom
                cRad = cropCornerRadius
                dirty = lookDirty
                lookDirty = false
            }
            val forced = forceRedraw.getAndSet(false)
            if (!freshFrame && !dirty && !forced) return
            if (!hasOesFrame && !forced) return

            updateOutQuad(cl, ct, cr, cb)

            val uMinCrop = cl.coerceIn(0f, 0.48f)
            val uMaxCrop = (1f - cr).coerceIn(uMinCrop + 0.1f, 1f)
            val vMinCrop = cb.coerceIn(0f, 0.48f)
            val vMaxCrop = (1f - ct).coerceIn(vMinCrop + 0.1f, 1f)
            val hasCrop = uMinCrop > 0.001f || vMinCrop > 0.001f || uMaxCrop < 0.999f || vMaxCrop < 0.999f
            val cropQuadW = (width * (uMaxCrop - uMinCrop)).coerceAtLeast(1f)
            val cropQuadH = (height * (vMaxCrop - vMinCrop)).coerceAtLeast(1f)

            val needsShading = !gradeSnapshot.isNeutral || fxSnapshot.isNotEmpty() || masksSnapshot.isNotEmpty()
            if (!needsShading) {
                // Fast single-pass path: sample decoded OES texture directly to the window surface.
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                GLES20.glViewport(0, 0, width, height)
                GLES20.glDisable(GLES20.GL_BLEND)
                if (hasOesFrame) {
                    if (hasCrop || cRad > 0.001f) {
                        GLES20.glClearColor(0f, 0f, 0f, 0f)
                        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                    }
                    if (cRad > 0.001f) {
                        GLES20.glUseProgram(roundOesProg.id)
                        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oes)
                        GLES20.glUniform1i(roundOesProg.uTex, 0)
                        GLES20.glUniformMatrix4fv(roundOesProg.uTexMatrix, 1, false, texMatrix, 0)
                        GLES20.glUniform1f(roundOesProg.uCornerRadius, cRad)
                        if (roundOesProg.uCropRect >= 0) GLES20.glUniform4f(roundOesProg.uCropRect, uMinCrop, vMinCrop, uMaxCrop, vMaxCrop)
                        GLES20.glUniform2f(roundOesProg.uQuadSize, cropQuadW, cropQuadH)
                        drawQuadBuf(outQuadBuf, roundOesProg.aPos, roundOesProg.aUv)
                    } else {
                        GLES20.glUseProgram(oesProg.id)
                        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oes)
                        GLES20.glUniform1i(oesProg.uTex, 0)
                        GLES20.glUniformMatrix4fv(oesProg.uTexMatrix, 1, false, texMatrix, 0)
                        GLES20.glUniform1f(oesProg.uAlpha, 1f)
                        if (oesProg.uCornerRadius >= 0) GLES20.glUniform1f(oesProg.uCornerRadius, 0f)
                        if (oesProg.uCropRect >= 0) GLES20.glUniform4f(oesProg.uCropRect, 0f, 0f, 1f, 1f)
                        if (oesProg.uQuadSize >= 0) GLES20.glUniform2f(oesProg.uQuadSize, width.toFloat(), height.toFloat())
                        drawQuadBuf(outQuadBuf, oesProg.aPos, oesProg.aUv)
                    }
                    egl.swapBuffers(window)
                    if (notifyFirstFrame.compareAndSet(true, false)) {
                        post { onFirstFramePresented?.invoke() }
                    }
                } else {
                    GLES20.glClearColor(0f, 0f, 0f, 0f)
                    GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
                    egl.swapBuffers(window)
                }
                return
            }

            if (!hasOesFrame) return
            ensurePingPongTargets()

            // Latch the latest OES frame into texture A at decoded/FBO resolution (up to 16x fewer pixels on proxy).
            if (freshFrame || !hasTextureA) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboA)
                GLES20.glViewport(0, 0, fboWidth, fboHeight)
                GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glUseProgram(oesProg.id)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oes)
                GLES20.glUniform1i(oesProg.uTex, 0)
                GLES20.glUniformMatrix4fv(oesProg.uTexMatrix, 1, false, texMatrix, 0)
                GLES20.glUniform1f(oesProg.uAlpha, 1f)
                if (oesProg.uCornerRadius >= 0) GLES20.glUniform1f(oesProg.uCornerRadius, 0f)
                if (oesProg.uCropRect >= 0) GLES20.glUniform4f(oesProg.uCropRect, 0f, 0f, 1f, 1f)
                if (oesProg.uQuadSize >= 0) GLES20.glUniform2f(oesProg.uQuadSize, fboWidth.toFloat(), fboHeight.toFloat())
                drawQuadCached(oesProg.aPos, oesProg.aUv)
                hasTextureA = true
            }

            val hasIsolateMasks = masksSnapshot.isNotEmpty() && masksSnapshot.any { it.scope == MaskScope.ISOLATE_EFFECTS }
            val hasCutoutMasks = masksSnapshot.isNotEmpty() && masksSnapshot.any { it.scope == MaskScope.ALPHA_CUTOUT }
            if (hasIsolateMasks && hasTextureA) {
                ensureOrigTarget()
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fboOrig)
                GLES20.glViewport(0, 0, fboWidth, fboHeight)
                GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glUseProgram(blitProg.id)
                bindTex2D(textureA, 0, blitProg.uTex)
                if (blitProg.uCornerRadius >= 0) GLES20.glUniform1f(blitProg.uCornerRadius, 0f)
                if (blitProg.uCropRect >= 0) GLES20.glUniform4f(blitProg.uCropRect, 0f, 0f, 1f, 1f)
                if (blitProg.uQuadSize >= 0) GLES20.glUniform2f(blitProg.uQuadSize, fboWidth.toFloat(), fboHeight.toFloat())
                drawQuadCached(blitProg.aPos, blitProg.aUv)
            }

            var curTex = textureA
            var outTex = textureB
            var outFbo = fboB
            var curFbo = fboA

            fun step(render: (input: Int, targetFbo: Int) -> Unit) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, outFbo)
                GLES20.glViewport(0, 0, fboWidth, fboHeight)
                GLES20.glDisable(GLES20.GL_BLEND)
                render(curTex, outFbo)
                val t = curTex; curTex = outTex; outTex = t
                val f = curFbo; curFbo = outFbo; outFbo = f
            }

            if (!gradeSnapshot.isNeutral) {
                step { input, _ -> runGrade(gradeSnapshot, input) }
            }
            for (pass in fxSnapshot) {
                step { input, _ -> runFx(pass, chromaSnapshot, input) }
            }

            if (hasCutoutMasks) {
                val matte = matteTexture(MaskScope.ALPHA_CUTOUT, masksSnapshot, localSnapshot)
                if (matte != 0) {
                    step { input, _ -> runCutout(input, matte) }
                }
            }
            if (hasIsolateMasks && textureOrig != 0) {
                val matte = matteTexture(MaskScope.ISOLATE_EFFECTS, masksSnapshot, localSnapshot)
                if (matte != 0) {
                    step { input, _ -> runIsolate(textureOrig, input, matte) }
                }
            }

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glDisable(GLES20.GL_BLEND)
            if (hasCrop || cRad > 0.001f || hasCutoutMasks || fxSnapshot.any { it.type == EffectType.CHROMA_KEY }) {
                GLES20.glClearColor(0f, 0f, 0f, 0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            }
            GLES20.glUseProgram(blitProg.id)
            bindTex2D(curTex, 0, blitProg.uTex)
            if (blitProg.uCornerRadius >= 0) GLES20.glUniform1f(blitProg.uCornerRadius, cRad)
            if (blitProg.uCropRect >= 0) GLES20.glUniform4f(blitProg.uCropRect, uMinCrop, vMinCrop, uMaxCrop, vMaxCrop)
            if (blitProg.uQuadSize >= 0) GLES20.glUniform2f(blitProg.uQuadSize, cropQuadW, cropQuadH)
            drawQuadBuf(outQuadBuf, blitProg.aPos, blitProg.aUv)

            egl.swapBuffers(window)
            if (notifyFirstFrame.compareAndSet(true, false)) {
                post { onFirstFramePresented?.invoke() }
            }
        }

        private fun runGrade(grade: ColorGrade, input: Int) {
            GLES20.glUseProgram(gradeProg.id)
            bindTex2D(input, 0, gradeProg.uTex)
            GLES20.glUniform3f(gradeProg.uLift, grade.lift.r, grade.lift.g, grade.lift.b)
            GLES20.glUniform3f(gradeProg.uGamma, grade.gamma.r, grade.gamma.g, grade.gamma.b)
            GLES20.glUniform3f(gradeProg.uGain, grade.gain.r, grade.gain.g, grade.gain.b)
            GLES20.glUniform3f(gradeProg.uOffset, grade.offset.r, grade.offset.g, grade.offset.b)
            GLES20.glUniform1f(gradeProg.uContrast, grade.contrast)
            GLES20.glUniform1f(gradeProg.uPivot, grade.pivot)
            GLES20.glUniform1f(gradeProg.uSat, (grade.saturation / 50f).coerceIn(0f, 2.5f))
            GLES20.glUniform1f(gradeProg.uTemp, grade.temp / 100f)
            GLES20.glUniform1f(gradeProg.uTint, grade.tint / 100f)
            GLES20.glUniform1f(gradeProg.uExposure, grade.exposure / 100f)
            GLES20.glUniform1f(gradeProg.uShadows, grade.shadows / 100f)
            GLES20.glUniform1f(gradeProg.uHighlights, grade.highlights / 100f)
            GLES20.glUniform1f(gradeProg.uColorBoost, grade.colorBoost / 100f)
            val hslActive = !grade.isHslNeutral
            GLES20.glUniform1f(gradeProg.uHslEnabled, if (hslActive) 1f else 0f)
            if (hslActive && gradeProg.uHsl >= 0) {
                val packed = if (cachedHslGrade == grade && cachedHslPacked != null) {
                    cachedHslPacked!!
                } else {
                    com.example.engine.ColorMath.packHslUniformArray(grade).also {
                        cachedHslGrade = grade
                        cachedHslPacked = it
                    }
                }
                GLES20.glUniform3fv(gradeProg.uHsl, 8, packed, 0)
            }
            drawQuadCached(gradeProg.aPos, gradeProg.aUv)
        }

        private fun runFx(pass: FxPass, chromaHex: Long, input: Int) {
            GLES20.glUseProgram(fxProg.id)
            bindTex2D(input, 0, fxProg.uTex)
            val isShadow = pass.type == EffectType.DROP_SHADOW
            val keyLong = if (isShadow) pass.colorHex else chromaHex
            val key = keyLong.toInt()
            val effP1 = if (isShadow) pass.p1 * (((keyLong ushr 24) and 0xFF) / 255f) else pass.p1
            GLES20.glUniform1i(fxProg.uFxType, ShaderLib.fxCode(pass.type))
            GLES20.glUniform3f(fxProg.uParams, effP1, pass.p2, pass.p3)
            GLES20.glUniform3f(
                fxProg.uKeyColor,
                ((key ushr 16) and 0xFF) / 255f,
                ((key ushr 8) and 0xFF) / 255f,
                (key and 0xFF) / 255f
            )
            val tw = if (fboWidth > 0) fboWidth else width
            val th = if (fboHeight > 0) fboHeight else height
            GLES20.glUniform2f(fxProg.uTexel, 1f / tw, 1f / th)
            GLES20.glUniform1f(fxProg.uTimeSec, (pass.localMs % 60_000L) / 1000f)
            GLES20.glUniform1f(fxProg.uAngleRad, Math.toRadians(pass.angleDeg.toDouble()).toFloat())
            drawQuadCached(fxProg.aPos, fxProg.aUv)
        }

        private fun runCutout(input: Int, matte: Int) {
            GLES20.glUseProgram(cutoutProg.id)
            bindTex2D(input, 0, cutoutProg.uTex)
            bindTex2D(matte, 1, cutoutProg.uMatteTex)
            drawQuadCached(cutoutProg.aPos, cutoutProg.aUv)
        }

        private fun runIsolate(orig: Int, fx: Int, matte: Int) {
            GLES20.glUseProgram(isolateProg.id)
            bindTex2D(orig, 0, isolateProg.uOrigTex)
            bindTex2D(fx, 1, isolateProg.uFxTex)
            bindTex2D(matte, 2, isolateProg.uMatteTex)
            drawQuadCached(isolateProg.aPos, isolateProg.aUv)
        }

        /**
         * The matte texture for [scope], rasterized at <= 320px long edge (linearly sampled on GPU)
         * and rebuilt at most every 100 ms using a reused direct ByteBuffer.
         */
        private fun matteTexture(scope: MaskScope, masks: List<ClipMask>, atMs: Long): Int {
            val bucket = (atMs / 100L) * 100L
            val key = masks.filter { it.scope == scope }
                .joinToString { "${it.id}:${it.enabled}:${it.type}:${it.inverted}:${it.opacity}:${it.centerX}:${it.centerY}:${it.width}:${it.height}:${it.rotationDeg}:${it.feather}" }
                .hashCode()
            val cached = mattes[scope]
            if (cached != null && cached.bucket == bucket && cached.key == key) return cached.texture

            val maxDim = max(width, height).coerceAtLeast(1)
            val scale = minOf(1f, 320f / maxDim.toFloat())
            val mw = (width * scale).toInt().coerceAtLeast(2)
            val mh = (height * scale).toInt().coerceAtLeast(2)

            val values = ShapeAndMaskEngine.buildCombinedAlphaMaskAtSize(
                w = mw,
                h = mh,
                masks = masks,
                localMs = atMs,
                desiredScope = scope
            ) ?: return 0

            val byteCount = mw * mh * 4
            var bb = matteBuf
            if (bb == null || bb.capacity() < byteCount) {
                bb = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
                matteBuf = bb
            }
            bb.clear()
            for (i in 0 until mw * mh) {
                val v = (values[i].coerceIn(0f, 1f) * 255f).toInt().toByte()
                bb.put(v); bb.put(v); bb.put(v); bb.put(v)
            }
            bb.flip()

            val texture = cached?.texture ?: GlUtil.createTexture2D(mw, mh)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            if (cached != null && cached.w == mw && cached.h == mh) {
                GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, 0, mw, mh, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb)
            } else {
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, mw, mh, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb
                )
            }
            mattes[scope] = Matte(texture, bucket, key, mw, mh)
            return texture
        }

        private fun bindTex2D(texture: Int, unit: Int, uniformLoc: Int) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
            GLES20.glUniform1i(uniformLoc, unit)
        }

        private fun releaseTargets() {
            if (fboA != 0) GlUtil.deleteFbo(fboA)
            if (fboB != 0) GlUtil.deleteFbo(fboB)
            if (textureA != 0) GlUtil.deleteTexture(textureA)
            if (textureB != 0) GlUtil.deleteTexture(textureB)
            if (fboOrig != 0) GlUtil.deleteFbo(fboOrig)
            if (textureOrig != 0) GlUtil.deleteTexture(textureOrig)
            fboA = 0; fboB = 0; textureA = 0; textureB = 0
            fboOrig = 0; textureOrig = 0
            fboWidth = 0; fboHeight = 0
            hasTextureA = false
            mattes.values.forEach { runCatching { GlUtil.deleteTexture(it.texture) } }
            mattes.clear()
        }

        fun release() {
            isWindowCurrent = false
            runCatching { source.setOnFrameAvailableListener(null) }
            releaseTargets()
            GlUtil.deleteTexture(oes)
            runCatching { playerSurface.release() }
            runCatching { source.release() }
            listOf(oesProg.id, roundOesProg.id, blitProg.id, gradeProg.id, fxProg.id, cutoutProg.id, isolateProg.id)
                .forEach { runCatching { GLES20.glDeleteProgram(it) } }
            egl.destroySurface(window)
            runCatching { egl.release() }
        }
    }
}
