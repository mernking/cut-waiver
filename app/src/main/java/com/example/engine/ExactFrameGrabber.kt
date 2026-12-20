package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.ArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

/**
 * Decodes the exact frame at a given time from a video file, at a given size.
 *
 * MediaMetadataRetriever was asked for "the closest frame" but on this hardware returns the keyframe before it, which
 * in footage with keyframes ten seconds apart is a picture from up to ten seconds earlier. Here the file's own decoder
 * seeks to the keyframe before the time and decodes forward, skipping every frame without drawing it, until the frame
 * whose timestamp is the one asked for; only that frame is drawn, scaled on the GPU and read back.
 *
 * The decoder for the last file is kept, so asking for a later time in it carries on decoding instead of starting over.
 * One instance, used from one thread.
 */
class ExactFrameGrabber(private val context: Context) {
    private val stThread = HandlerThread("grab-frames").apply { start() }
    private val stHandler = Handler(stThread.looper)

    private var display: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var pbuffer: EGLSurface? = null
    private var program = 0
    private var aPosLoc = -1
    private var uSrcLoc = -1
    private var uTexLoc = -1
    private var oesTex = 0
    private var rbFbo = 0
    private var rbTex = 0
    private var rbW = 0
    private var rbH = 0
    private var rbBuf: ByteBuffer? = null
    private lateinit var texture: SurfaceTexture
    private lateinit var surface: Surface
    private val frameLock = ReentrantLock()
    private val frameCondition = frameLock.newCondition()
    private var frameReady = false
    private val texM = FloatArray(16)
    private lateinit var quad: FloatBuffer

    // The open file, if any.
    private var source: String? = null
    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var inputDone = false
    /** Timestamp of the last frame the decoder put out (drawn or skipped); -1 before the first. */
    private var lastOutUs = -1L
    private var frameUs = 33_333L
    private var mime = ""
    private var srcWidth = 0
    private var srcHeight = 0
    private var srcRotationDeg = 0

    private fun setUpGl(): Boolean {
        if (eglContext != null && eglContext != EGL14.EGL_NO_CONTEXT && display != null && pbuffer != null) return true
        val disp = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (disp == null || disp == EGL14.EGL_NO_DISPLAY) {
            Log.e("ExactFrameGrabber", "No EGL display")
            return false
        }
        val v = IntArray(2)
        if (!EGL14.eglInitialize(disp, v, 0, v, 1)) {
            Log.e("ExactFrameGrabber", "eglInitialize failed")
            return false
        }
        val configs = arrayOfNulls<EGLConfig>(1)
        val numCfg = IntArray(1)
        if (!EGL14.eglChooseConfig(
                disp,
                intArrayOf(
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE
                ),
                0, configs, 0, 1, numCfg, 0,
            ) || numCfg[0] <= 0 || configs[0] == null
        ) {
            Log.e("ExactFrameGrabber", "eglChooseConfig failed")
            EGL14.eglTerminate(disp)
            return false
        }
        val cfg = configs[0]!!
        val ctx = EGL14.eglCreateContext(
            disp, cfg, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0
        )
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) {
            Log.e("ExactFrameGrabber", "eglCreateContext failed")
            EGL14.eglTerminate(disp)
            return false
        }
        // Offscreen rendering goes to an FBO, so the pbuffer only needs to be 1x1.
        val surf = EGL14.eglCreatePbufferSurface(
            disp, cfg,
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0
        )
        if (surf == null || surf == EGL14.EGL_NO_SURFACE) {
            Log.e("ExactFrameGrabber", "Failed to create pbuffer surface")
            EGL14.eglDestroyContext(disp, ctx)
            EGL14.eglTerminate(disp)
            return false
        }
        if (!EGL14.eglMakeCurrent(disp, surf, surf, ctx)) {
            Log.e("ExactFrameGrabber", "EGL context make current failed")
            EGL14.eglDestroySurface(disp, surf)
            EGL14.eglDestroyContext(disp, ctx)
            EGL14.eglTerminate(disp)
            return false
        }
        display = disp
        eglContext = ctx
        pbuffer = surf
        program = link(VERTEX, FRAGMENT)
        aPosLoc = GLES20.glGetAttribLocation(program, "aPos")
        uSrcLoc = GLES20.glGetUniformLocation(program, "uSrc")
        uTexLoc = GLES20.glGetUniformLocation(program, "uTex")
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        oesTex = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        texture = SurfaceTexture(oesTex)
        texture.setOnFrameAvailableListener({
            frameLock.lock()
            try {
                frameReady = true
                frameCondition.signalAll()
            } finally {
                frameLock.unlock()
            }
        }, stHandler)
        surface = Surface(texture)
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
        return true
    }

    private fun link(vs: String, fs: String): Int {
        fun sh(type: Int, src: String) = GLES20.glCreateShader(type).also {
            GLES20.glShaderSource(it, src)
            GLES20.glCompileShader(it)
        }
        return GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, sh(GLES20.GL_VERTEX_SHADER, vs))
            GLES20.glAttachShader(it, sh(GLES20.GL_FRAGMENT_SHADER, fs))
            GLES20.glLinkProgram(it)
        }
    }

    /**
     * The frame of [path] (a file path or content URI) whose timestamp is [timeUs] (or the one just after, if none is
     * exactly there), as a [w] × [h] bitmap. Null if it cannot be read. [cancelled] is polled to give up early.
     * Pass [allIntra] = true for all-keyframe SCRUB proxies to jump directly with SEEK_TO_CLOSEST_SYNC.
     */
    fun grab(path: String, timeUs: Long, w: Int, h: Int, allIntra: Boolean = false, cancelled: () -> Boolean): Bitmap? {
        val t0 = System.nanoTime()
        var decoded = 0
        fun log(what: String) = android.util.Log.d("ExactFrameGrabber", "GRAB $what ${path.substringAfterLast('/')} @${timeUs / 1000}ms: ${(System.nanoTime() - t0) / 1_000_000}ms, decoded $decoded")
        try {
            if (!setUpGl()) { log("gl unavailable"); return null }
            val disp = display ?: return null
            val surf = pbuffer ?: return null
            val ctx = eglContext ?: return null
            if (!EGL14.eglMakeCurrent(disp, surf, surf, ctx)) { log("eglMakeCurrent failed"); return null }
            if (source != path || extractor == null) open(path) ?: run { log("could not open"); return null }
            val ex = extractor!!
            val dec = codec!!
            // All-intra SCRUB proxies jump straight to the closest keyframe in 1 frame.
            // Long-GOP sources carry on forward when close, otherwise seek to PREVIOUS_SYNC.
            val needSeek = allIntra || lastOutUs < 0 || timeUs < lastOutUs - frameUs / 2 || timeUs - lastOutUs > 3_000_000L || inputDone
            if (needSeek) {
                val mode = if (allIntra) MediaExtractor.SEEK_TO_CLOSEST_SYNC else MediaExtractor.SEEK_TO_PREVIOUS_SYNC
                ex.seekTo(timeUs, mode)
                dec.flush()
                inputDone = false
                lastOutUs = -1L
            }
            val info = MediaCodec.BufferInfo()
            var spins = 0
            while (true) {
                if (cancelled()) { Log.d("ExactFrameGrabber", "cancelled"); return null }
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(dec.getInputBuffer(i)!!, 0)
                        if (n < 0) {
                            dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            dec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 2_000)
                if (o >= 0) {
                    val pts = info.presentationTimeUs
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    // The wanted frame: the first whose time reaches the one asked for (within half a frame), or the last.
                    val hit = pts >= timeUs - frameUs / 2 || eos
                    lastOutUs = pts
                    decoded++
                    if (!hit) {
                        dec.releaseOutputBuffer(o, false)
                        continue
                    }
                    frameLock.lock()
                    try { frameReady = false } finally { frameLock.unlock() }
                    dec.releaseOutputBuffer(o, true)
                    frameLock.lock()
                    try {
                        val until = System.currentTimeMillis() + 1000
                        while (!frameReady && System.currentTimeMillis() < until) {
                            frameCondition.await(50, TimeUnit.MILLISECONDS)
                        }
                        if (!frameReady) { log("no frame drawn"); return null }
                    } finally {
                        frameLock.unlock()
                    }
                    texture.updateTexImage()
                    texture.getTransformMatrix(texM)
                    val (fitW, fitH) = fitWithinBounds(srcWidth, srcHeight, srcRotationDeg, w, h)
                    return readBack(fitW, fitH).also { log("ok") }
                } else if (o == MediaCodec.INFO_TRY_AGAIN_LATER && inputDone && ++spins > 500) { log("ran out"); return null }
            }
        } catch (e: Exception) {
            log("failed: ${e.javaClass.simpleName} ${e.message}")
            close()
            return null
        }
    }

    private fun open(path: String): Unit? {
        close()
        val ex = MediaExtractor()
        try {
            if (path.startsWith("file://")) ex.setDataSource(Uri.parse(path).path!!)
            else if (path.startsWith("/")) ex.setDataSource(path)
            else ex.setDataSource(context, Uri.parse(path), null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true } ?: run { ex.release(); return null }
            val f = ex.getTrackFormat(track)
            ex.selectTrack(track)
            if (f.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                val fps = runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }.getOrElse { f.getFloat(MediaFormat.KEY_FRAME_RATE) }
                if (fps > 1f) frameUs = (1_000_000f / fps).toLong()
            }
            mime = f.getString(MediaFormat.KEY_MIME)!!
            var dec: MediaCodec? = null
            try {
                dec = MediaCodec.createDecoderByType(mime)
                // Non-realtime priority so frame grabs never preempt playback, proxy, or export codecs.
                f.setInteger(MediaFormat.KEY_PRIORITY, 1)
                f.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                }
                try {
                    dec.configure(f, surface, null, 0)
                } catch (_: Exception) {
                    runCatching { dec.release() }
                    dec = MediaCodec.createDecoderByType(mime)
                    val plainFormat = ex.getTrackFormat(track)
                    plainFormat.setInteger(MediaFormat.KEY_PRIORITY, 1)
                    dec.configure(plainFormat, surface, null, 0)
                }
                dec.start()
                val rawW = if (f.containsKey(MediaFormat.KEY_WIDTH)) f.getInteger(MediaFormat.KEY_WIDTH) else 0
                val rawH = if (f.containsKey(MediaFormat.KEY_HEIGHT)) f.getInteger(MediaFormat.KEY_HEIGHT) else 0
                val cropW = if (f.containsKey("crop-left") && f.containsKey("crop-right")) {
                    f.getInteger("crop-right") - f.getInteger("crop-left") + 1
                } else 0
                val cropH = if (f.containsKey("crop-top") && f.containsKey("crop-bottom")) {
                    f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1
                } else 0
                srcWidth = if (cropW > 0) cropW else rawW
                srcHeight = if (cropH > 0) cropH else rawH
                srcRotationDeg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && f.containsKey(MediaFormat.KEY_ROTATION)) {
                    f.getInteger(MediaFormat.KEY_ROTATION)
                } else 0
                extractor = ex
                codec = dec
                source = path
                inputDone = false
                lastOutUs = -1L
                return Unit
            } catch (e: Exception) {
                runCatching { dec?.release() }
                runCatching { ex.release() }
                return null
            }
        } catch (e: Exception) {
            runCatching { ex.release() }
            return null
        }
    }

    /** Draws the decoded frame into a reusable [w] × [h] FBO and reads it back, top row first. */
    private fun readBack(w: Int, h: Int): Bitmap {
        if (rbFbo == 0 || rbTex == 0 || rbW != w || rbH != h) {
            if (rbFbo != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(rbFbo), 0)
            if (rbTex != 0) GLES20.glDeleteTextures(1, intArrayOf(rbTex), 0)
            val tx = IntArray(1)
            GLES20.glGenTextures(1, tx, 0)
            rbTex = tx[0]
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, rbTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            val fb = IntArray(1)
            GLES20.glGenFramebuffers(1, fb, 0)
            rbFbo = fb[0]
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, rbFbo)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, rbTex, 0)
            rbW = w
            rbH = h
        } else {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, rbFbo)
        }
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glUniform1i(uSrcLoc, 0)
        GLES20.glUniformMatrix4fv(uTexLoc, 1, false, texM, 0)
        quad.position(0)
        GLES20.glEnableVertexAttribArray(aPosLoc)
        GLES20.glVertexAttribPointer(aPosLoc, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        val byteCount = w * h * 4
        var buf = rbBuf
        if (buf == null || buf.capacity() < byteCount) {
            buf = ByteBuffer.allocateDirect(byteCount).order(ByteOrder.nativeOrder())
            rbBuf = buf
        }
        buf.clear()
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        buf.rewind()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(buf)
        return bmp
    }

    /** Lets go of the decoder (and its hardware), e.g. while proxies are being made. */
    fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor?.release() }
        codec = null
        extractor = null
        source = null
        lastOutUs = -1L
        srcWidth = 0
        srcHeight = 0
        srcRotationDeg = 0
    }

    private fun fitWithinBounds(
        rawW: Int,
        rawH: Int,
        rotationDeg: Int,
        maxW: Int,
        maxH: Int
    ): Pair<Int, Int> {
        val safeMaxW = maxW.coerceAtLeast(2)
        val safeMaxH = maxH.coerceAtLeast(2)
        if (rawW <= 0 || rawH <= 0) return safeMaxW to safeMaxH
        val normRot = ((rotationDeg % 360) + 360) % 360
        val dispW = (if (normRot == 90 || normRot == 270) rawH else rawW).toFloat()
        val dispH = (if (normRot == 90 || normRot == 270) rawW else rawH).toFloat()
        val scale = minOf(safeMaxW / dispW, safeMaxH / dispH)
        val outW = (dispW * scale).toInt().coerceIn(2, safeMaxW)
        val outH = (dispH * scale).toInt().coerceIn(2, safeMaxH)
        return outW to outH
    }

    fun release() {
        close()
        if (rbFbo != 0) { runCatching { GLES20.glDeleteFramebuffers(1, intArrayOf(rbFbo), 0) }; rbFbo = 0 }
        if (rbTex != 0) { runCatching { GLES20.glDeleteTextures(1, intArrayOf(rbTex), 0) }; rbTex = 0 }
        rbW = 0; rbH = 0; rbBuf = null
        runCatching { if (::texture.isInitialized) texture.setOnFrameAvailableListener(null) }
        runCatching { if (::surface.isInitialized) surface.release() }
        runCatching { if (::texture.isInitialized) texture.release() }
        val disp = display
        val ctx = eglContext
        val surf = pbuffer
        if (disp != null && disp != EGL14.EGL_NO_DISPLAY) {
            runCatching {
                EGL14.eglMakeCurrent(disp, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            }
            if (ctx != null && ctx != EGL14.EGL_NO_CONTEXT) {
                runCatching { EGL14.eglDestroyContext(disp, ctx) }
            }
            if (surf != null && surf != EGL14.EGL_NO_SURFACE) {
                runCatching { EGL14.eglDestroySurface(disp, surf) }
            }
            runCatching { EGL14.eglTerminate(disp) }
            runCatching { EGL14.eglReleaseThread() }
        }
        eglContext = null
        display = null
        pbuffer = null
        stThread.quitSafely()
    }

    private companion object {
        // Drawn upside down on purpose: glReadPixels reads the bottom row first, so the bitmap comes out upright.
        const val VERTEX = """
attribute vec2 aPos;
uniform mat4 uTex;
varying vec2 vUv;
void main() {
    vec2 t = aPos * 0.5 + 0.5;
    vUv = (uTex * vec4(t, 0.0, 1.0)).xy;
    gl_Position = vec4(aPos.x, -aPos.y, 0.0, 1.0);
}
"""
        const val FRAGMENT = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vUv;
uniform samplerExternalOES uSrc;
void main() { gl_FragColor = vec4(texture2D(uSrc, vUv).rgb, 1.0); }
"""
    }
}