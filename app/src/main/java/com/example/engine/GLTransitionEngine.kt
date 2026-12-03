package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.withSave
import com.example.model.ClipTransition
import com.example.model.GLTransitionType
import com.example.model.TimelineClip
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * GL-Transitions compatible rendering engine modeled after https://github.com/gl-transitions/gl-transitions.
 * Evaluates normalized progress [0..1] for each clip's `transitionIn` and renders authentic transition blends.
 */
object GLTransitionEngine {

    fun evaluateProgress(clip: TimelineClip, playheadMs: Long): Float? =
        evaluateInProgress(clip, playheadMs)

    fun evaluateInProgress(clip: TimelineClip, playheadMs: Long): Float? {
        val tr = clip.transitionIn ?: return null
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val endTr = (clip.startTimeMs + tr.durationMs).coerceAtMost(clip.endTimeMs)
        if (playheadMs < clip.startTimeMs || playheadMs >= endTr) return null
        val span = (endTr - clip.startTimeMs).coerceAtLeast(1L).toFloat()
        return ((playheadMs - clip.startTimeMs) / span).coerceIn(0f, 1f)
    }

    fun evaluateOutProgress(clip: TimelineClip, playheadMs: Long): Float? {
        val tr = clip.transitionOut ?: return null
        if (tr.type == GLTransitionType.NONE || tr.durationMs <= 0L) return null
        val startTr = (clip.endTimeMs - tr.durationMs).coerceAtLeast(clip.startTimeMs)
        if (playheadMs < startTr || playheadMs >= clip.endTimeMs) return null
        val span = (clip.endTimeMs - startTr).coerceAtLeast(1L).toFloat()
        return ((playheadMs - startTr) / span).coerceIn(0f, 1f)
    }

    fun blendFrames(
        fromBmp: Bitmap?,
        toBmp: Bitmap,
        transition: ClipTransition,
        progress: Float
    ): Bitmap {
        val p = progress.coerceIn(0f, 1f)
        val w = toBmp.width.coerceAtLeast(1)
        val h = toBmp.height.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val baseFrom = fromBmp ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(12, 12, 14))
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (transition.type) {
            GLTransitionType.NONE -> {
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
            }
            GLTransitionType.FADE -> {
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                paint.alpha = (p * 255).toInt()
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
            }
            GLTransitionType.FADE_COLOR -> {
                if (p < 0.5f) {
                    val a = 1f - (p * 2f)
                    canvas.drawColor(Color.rgb(10, 10, 14))
                    paint.alpha = (a * 255).toInt().coerceIn(0, 255)
                    canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                } else {
                    val a = (p - 0.5f) * 2f
                    canvas.drawColor(Color.rgb(10, 10, 14))
                    paint.alpha = (a * 255).toInt().coerceIn(0, 255)
                    canvas.drawBitmap(toBmp, 0f, 0f, paint)
                }
            }
            GLTransitionType.DIRECTIONAL_WIPE -> {
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                val rad = Math.toRadians(transition.angleDeg.toDouble())
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                canvas.withSave {
                    if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) {
                        val splitX = if (dx >= 0f) w * p else w * (1f - p)
                        if (dx >= 0f) clipRect(0f, 0f, splitX, h.toFloat())
                        else clipRect(splitX, 0f, w.toFloat(), h.toFloat())
                    } else {
                        val splitY = if (dy >= 0f) h * p else h * (1f - p)
                        if (dy >= 0f) clipRect(0f, 0f, w.toFloat(), splitY)
                        else clipRect(0f, splitY, w.toFloat(), h.toFloat())
                    }
                    drawBitmap(toBmp, 0f, 0f, paint)
                }
            }
            GLTransitionType.DIRECTIONAL_SLIDE -> {
                val rad = Math.toRadians(transition.angleDeg.toDouble())
                val dx = cos(rad).toFloat()
                val dy = sin(rad).toFloat()
                if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) {
                    val sign = if (dx >= 0f) 1f else -1f
                    canvas.drawBitmap(baseFrom, sign * w * p, 0f, paint)
                    canvas.drawBitmap(toBmp, sign * w * (p - 1f), 0f, paint)
                } else {
                    val sign = if (dy >= 0f) 1f else -1f
                    canvas.drawBitmap(baseFrom, 0f, sign * h * p, paint)
                    canvas.drawBitmap(toBmp, 0f, sign * h * (p - 1f), paint)
                }
            }
            GLTransitionType.DOORWAY -> {
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
                val halfOpen = (w * 0.5f) * p
                canvas.withSave {
                    clipRect(0f, 0f, (w * 0.5f - halfOpen).coerceAtLeast(0f), h.toFloat())
                    drawBitmap(baseFrom, -halfOpen, 0f, paint)
                }
                canvas.withSave {
                    clipRect((w * 0.5f + halfOpen).coerceAtMost(w.toFloat()), 0f, w.toFloat(), h.toFloat())
                    drawBitmap(baseFrom, halfOpen, 0f, paint)
                }
            }
            GLTransitionType.CROSS_ZOOM -> {
                val fromScale = 1f + p * 0.7f
                val toScale = 1.6f - p * 0.6f
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    scale(fromScale, fromScale)
                    drawBitmap(baseFrom, -w / 2f, -h / 2f, paint)
                }
                paint.alpha = (p * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    scale(toScale, toScale)
                    drawBitmap(toBmp, -w / 2f, -h / 2f, paint)
                }
            }
            GLTransitionType.ZOOM_CIRCLES -> {
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                val maxR = Math.hypot((w / 2.0), (h / 2.0)).toFloat() * 1.15f
                val ringScale = (0.65f + 0.35f * p)
                val path = Path().apply {
                    addCircle(w / 2f, h / 2f, maxR * p, Path.Direction.CW)
                }
                canvas.withSave {
                    clipPath(path)
                    translate(w / 2f, h / 2f)
                    scale(ringScale, ringScale)
                    drawBitmap(toBmp, -w / 2f, -h / 2f, paint)
                }
            }
            GLTransitionType.CIRCLE_OPEN -> {
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                val maxR = Math.hypot((w / 2.0), (h / 2.0)).toFloat() * 1.05f
                val path = Path().apply {
                    addCircle(w / 2f, h / 2f, maxR * p, Path.Direction.CW)
                }
                canvas.withSave {
                    clipPath(path)
                    drawBitmap(toBmp, 0f, 0f, paint)
                }
            }
            GLTransitionType.RADIAL -> {
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                val r = Math.hypot(w.toDouble(), h.toDouble()).toFloat()
                val oval = RectF(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r)
                val path = Path().apply {
                    moveTo(w / 2f, h / 2f)
                    arcTo(oval, -90f, 360f * p, false)
                    close()
                }
                canvas.withSave {
                    clipPath(path)
                    drawBitmap(toBmp, 0f, 0f, paint)
                }
            }
            GLTransitionType.WINDOW_SLICE -> {
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                val slices = 10
                val sliceW = w / slices.toFloat()
                for (i in 0 until slices) {
                    val left = i * sliceW
                    val threshold = (i.toFloat() / slices) * 0.45f
                    val sliceProg = ((p - threshold) / 0.55f).coerceIn(0f, 1f)
                    if (sliceProg > 0f) {
                        canvas.withSave {
                            clipRect(left, 0f, left + sliceW * sliceProg, h.toFloat())
                            drawBitmap(toBmp, 0f, 0f, paint)
                        }
                    }
                }
            }
            GLTransitionType.SWIRL -> {
                val rot = sin(p * PI.toFloat()) * 180f
                val scale = 1f - 0.15f * sin(p * PI.toFloat())
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    rotate(rot)
                    scale(scale, scale)
                    drawBitmap(baseFrom, -w / 2f, -h / 2f, paint)
                }
                paint.alpha = (p * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    rotate(-rot * (1f - p))
                    drawBitmap(toBmp, -w / 2f, -h / 2f, paint)
                }
            }
            GLTransitionType.RIPPLE -> {
                val wave = sin(p * PI.toFloat() * 4f) * (1f - p) * 0.08f
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    scale(1f + wave, 1f - wave * 0.6f)
                    drawBitmap(baseFrom, -w / 2f, -h / 2f, paint)
                }
                paint.alpha = (p * 255).toInt()
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
            }
            GLTransitionType.DREAMY -> {
                val driftX = sin(p * PI.toFloat() * 2f) * w * 0.025f * (1f - p)
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.drawBitmap(baseFrom, driftX, 0f, paint)
                paint.alpha = (p * 255).toInt()
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
                val mistAlpha = (sin(p * PI.toFloat()) * 85f).toInt().coerceIn(0, 100)
                canvas.drawColor(Color.argb(mistAlpha, 255, 240, 224))
            }
            GLTransitionType.LUMINANCE_MELT -> {
                val meltScale = 1f + p * 0.08f
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.withSave {
                    translate(w / 2f, h / 2f)
                    scale(meltScale, meltScale)
                    drawBitmap(baseFrom, -w / 2f, -h / 2f, paint)
                }
                paint.alpha = ((p * p) * 255).toInt().coerceIn(0, 255)
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
            }
            GLTransitionType.CUBE -> {
                val splitX = w * (1f - p)
                canvas.withSave {
                    val mFrom = Matrix()
                    mFrom.setScale((1f - p).coerceAtLeast(0.01f), 1f)
                    drawBitmap(baseFrom, mFrom, paint)
                }
                canvas.withSave {
                    val mTo = Matrix()
                    mTo.setScale(p.coerceAtLeast(0.01f), 1f)
                    mTo.postTranslate(splitX, 0f)
                    drawBitmap(toBmp, mTo, paint)
                }
            }
            GLTransitionType.BURN -> {
                paint.alpha = ((1f - p) * 255).toInt()
                canvas.drawBitmap(baseFrom, 0f, 0f, paint)
                paint.alpha = (p * 255).toInt()
                canvas.drawBitmap(toBmp, 0f, 0f, paint)
                val flareAlpha = (sin(p * PI.toFloat()) * 190f).toInt().coerceIn(0, 210)
                canvas.drawColor(Color.argb(flareAlpha, 255, 130, 32))
            }
            GLTransitionType.GLITCH -> {
                val slices = 8
                val sliceH = h / slices.toFloat()
                for (i in 0 until slices) {
                    val top = i * sliceH
                    val shift = sin((p * 18f + i * 2.1f)) * w * 0.08f * sin(p * PI.toFloat())
                    val src = if ((i + (p * 10).toInt()) % 2 == 0) toBmp else baseFrom
                    canvas.withSave {
                        clipRect(0f, top, w.toFloat(), top + sliceH)
                        drawBitmap(src, shift, 0f, paint)
                    }
                }
            }
            GLTransitionType.PIXELIZE -> {
                val factor = (1f - 0.88f * sin(p * PI.toFloat())).coerceIn(0.06f, 1f)
                val pw = (w * factor).toInt().coerceAtLeast(6)
                val ph = (h * factor).toInt().coerceAtLeast(6)
                val src = if (p < 0.5f) baseFrom else toBmp
                val small = Bitmap.createScaledBitmap(src, pw, ph, false)
                val pix = Bitmap.createScaledBitmap(small, w, h, false)
                canvas.drawBitmap(pix, 0f, 0f, paint)
                small.recycle()
                pix.recycle()
            }
        }
        if (fromBmp == null) baseFrom.recycle()
        return out
    }
}
